import ARKit
import AVFoundation
import CoreImage
import ImageIO
import UIKit

/// The camera and LiDAR. It measures nothing itself: it hands the page pictures, depth, the lens numbers
/// and where the phone was, and the page does the maths. That way the maths can be updated without a new app.
final class DepthCamera: NSObject, ARSessionDelegate {
    static var hasLidar: Bool { ARWorldTrackingConfiguration.supportsFrameSemantics(.sceneDepth) }

    let view = ARSCNView()
    private let work = DispatchQueue(label: "rubescast.depth")
    private let drawing = CIContext(options: [.cacheIntermediates: false])

    private struct Burst {
        let count: Int, every: Int, pictures: Int
        var seen = 0
        var got: [[String: Any]] = []
        let done: ([[String: Any]]?) -> Void
    }
    private var burst: Burst?
    private var running = false

    override init() {
        super.init()
        view.session.delegate = self
        view.session.delegateQueue = work
        view.automaticallyUpdatesLighting = false
        view.rendersCameraGrain = false
    }

    func start(_ done: @escaping (String?) -> Void) {
        guard Self.hasLidar else { return done("no lidar") }
        AVCaptureDevice.requestAccess(for: .video) { ok in
            DispatchQueue.main.async {
                guard ok else { return done("camera off") }
                let c = ARWorldTrackingConfiguration()
                c.frameSemantics = [.sceneDepth]
                c.planeDetection = []
                c.environmentTexturing = .none
                c.isAutoFocusEnabled = true
                self.view.isHidden = false
                self.view.session.run(c, options: [.resetTracking, .removeExistingAnchors])
                UIApplication.shared.isIdleTimerDisabled = true
                self.running = true
                done(nil)
            }
        }
    }

    func stop() {
        guard running else { return }
        running = false
        view.session.pause()
        view.isHidden = true
        UIApplication.shared.isIdleTimerDisabled = false
        work.async {
            self.burst?.done(nil)
            self.burst = nil
        }
    }

    @MainActor func look(maxSide: Int, _ done: @escaping ([String: Any]?) -> Void) {
        let turn = Self.turn(for: view)
        guard running, let frame = view.session.currentFrame else { return done(nil) }
        work.async {
            let d = self.pack(frame, turn: turn, picture: maxSide, depth: false)
            DispatchQueue.main.async { done(d) }
        }
    }

    @MainActor func burst(count: Int, every: Int, pictures: Int, _ done: @escaping ([[String: Any]]?) -> Void) {
        let turn = Self.turn(for: view)
        work.async {
            guard self.running, self.burst == nil else { return DispatchQueue.main.async { done(nil) } }
            self.turnNow = turn
            self.burst = Burst(count: max(1, count), every: max(1, every), pictures: max(1, pictures)) { r in
                DispatchQueue.main.async { done(r) }
            }
        }
    }
    private var turnNow = 1

    // MARK: ARSessionDelegate, on the work queue

    func session(_ session: ARSession, didUpdate frame: ARFrame) {
        guard var b = burst else { return }
        // skip moments when the phone isn't sure where it is
        guard case .normal = frame.camera.trackingState, frame.sceneDepth != nil else { return }
        b.seen += 1
        if (b.seen - 1) % b.every == 0 {
            let step = max(1, b.count / b.pictures)
            let wantsPicture = b.got.count % step == 0
            if let d = pack(frame, turn: turnNow, picture: wantsPicture ? 1920 : 0, depth: true) { b.got.append(d) }
        }
        if b.got.count >= b.count {
            burst = nil
            b.done(b.got)
        } else {
            burst = b
        }
    }

    func session(_ session: ARSession, didFailWithError error: Error) {
        burst?.done(nil)
        burst = nil
    }

    // MARK: Packing one moment for the page

    private func pack(_ frame: ARFrame, turn: Int, picture: Int, depth: Bool) -> [String: Any]? {
        let size = frame.camera.imageResolution
        var scale: CGFloat = 1
        if picture > 0 { scale = min(1, CGFloat(picture) / max(size.width, size.height)) }
        let k = frame.camera.intrinsics, s = Float(scale), t = frame.camera.transform
        var out: [String: Any] = [
            "w": Int((size.width * scale).rounded()), "h": Int((size.height * scale).rounded()), "turn": turn,
            "K": [k[0][0] * s, k[1][1] * s, k[2][0] * s, k[2][1] * s].map(Double.init),
            "T": [t.columns.0, t.columns.1, t.columns.2, t.columns.3].flatMap { [$0.x, $0.y, $0.z, $0.w] }.map(Double.init),
        ]
        if picture > 0 {
            var image = CIImage(cvPixelBuffer: frame.capturedImage)
            if scale < 1 { image = image.transformed(by: CGAffineTransform(scaleX: scale, y: scale)) }
            guard let jpg = drawing.jpegRepresentation(of: image, colorSpace: CGColorSpaceCreateDeviceRGB(),
                                                       options: [kCGImageDestinationLossyCompressionQuality as CIImageRepresentationOption: 0.9])
            else { return nil }
            out["jpg"] = jpg.base64EncodedString()
        }
        if depth {
            guard let d = frame.sceneDepth, let confidence = d.confidenceMap,
                  let metres = Self.bytes(d.depthMap, per: 4), let sure = Self.bytes(confidence, per: 1) else { return nil }
            out["dw"] = CVPixelBufferGetWidth(d.depthMap)
            out["dh"] = CVPixelBufferGetHeight(d.depthMap)
            out["d"] = metres.base64EncodedString()
            out["c"] = sure.base64EncodedString()
        }
        return out
    }

    /// Rows can have padding at the end, so copy them one at a time.
    private static func bytes(_ b: CVPixelBuffer, per: Int) -> Data? {
        CVPixelBufferLockBaseAddress(b, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(b, .readOnly) }
        guard let base = CVPixelBufferGetBaseAddress(b) else { return nil }
        let row = CVPixelBufferGetWidth(b) * per, stride = CVPixelBufferGetBytesPerRow(b)
        var out = Data(capacity: row * CVPixelBufferGetHeight(b))
        for y in 0..<CVPixelBufferGetHeight(b) {
            out.append(base.advanced(by: y * stride).assumingMemoryBound(to: UInt8.self), count: row)
        }
        return out
    }

    /// How far to turn the sensor's picture clockwise so it is the right way up: 1 is a phone held upright.
    @MainActor private static func turn(for view: UIView) -> Int {
        switch view.window?.windowScene?.interfaceOrientation {
        case .landscapeRight: return 0
        case .landscapeLeft: return 2
        case .portraitUpsideDown: return 3
        default: return 1
        }
    }
}
