import ARKit
import Photos
import UIKit
import WebKit

/// RubesCast itself is the web app. This puts it on the whole screen and lends it the LiDAR sensor.
/// The camera picture sits behind the page, so the page draws its own buttons on top.
final class MainViewController: UIViewController, WKNavigationDelegate, WKUIDelegate, WKScriptMessageHandlerWithReply {
    private static let home = URL(string: "https://herbcast-fish.higgsfield.app/app/")!

    private let depth = DepthCamera()
    private var web: WKWebView!

    override var preferredStatusBarStyle: UIStatusBarStyle { .lightContent }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black

        depth.view.isHidden = true
        view.addSubview(depth.view)

        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        // Needed for the page to work with no signal. Info.plist lists the one address this covers.
        config.limitsNavigationsToAppBoundDomains = true
        config.userContentController.addScriptMessageHandler(self, contentWorld: .page, name: "lidar")

        web = WKWebView(frame: view.bounds, configuration: config)
        web.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        web.scrollView.contentInsetAdjustmentBehavior = .never
        web.navigationDelegate = self
        web.uiDelegate = self
        web.isOpaque = false
        web.backgroundColor = .clear
        web.scrollView.backgroundColor = .clear
        view.addSubview(web)
        web.load(URLRequest(url: Self.home))

        NotificationCenter.default.addObserver(self, selector: #selector(wentAway),
                                               name: UIApplication.didEnterBackgroundNotification, object: nil)
    }

    /// The whole camera picture, 3 by 4, a little above the middle. The page draws its box to the same numbers.
    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        let w = view.bounds.width, h = w * 4 / 3
        depth.view.frame = CGRect(x: 0, y: (view.bounds.height - h) * 0.35, width: w, height: h)
    }

    @objc private func wentAway() { depth.stop() }

    // MARK: The page asks, the sensor answers

    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage,
                               replyHandler: @escaping @MainActor @Sendable (Any?, String?) -> Void) {
        // Only our own page, in its main frame, may use the camera
        guard message.frameInfo.isMainFrame, message.frameInfo.securityOrigin.host == Self.home.host,
              let ask = message.body as? [String: Any], let what = ask["do"] as? String else {
            return replyHandler(nil, "not allowed")
        }
        switch what {
        case "hello":
            replyHandler(["lidar": DepthCamera.hasLidar], nil)
        case "start":
            depth.start { error in
                if let error { return replyHandler(nil, error) }
                replyHandler(true, nil)
            }
        case "stop":
            depth.stop()
            replyHandler(true, nil)
        case "look":
            // one small picture for the live name and box
            depth.look(maxSide: ask["max"] as? Int ?? 960) { replyHandler($0, $0 == nil ? "no picture yet" : nil) }
        case "burst":
            depth.burst(count: min(ask["n"] as? Int ?? 12, 30), every: ask["every"] as? Int ?? 4,
                        pictures: min(ask["pics"] as? Int ?? 3, 8)) { replyHandler($0, $0 == nil ? "no depth" : nil) }
        case "photo":
            // a catch photo, straight into Apple Photos
            guard let text = ask["jpg"] as? String, let jpg = Data(base64Encoded: text) else { return replyHandler(nil, "no photo") }
            PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
                guard status == .authorized || status == .limited else {
                    return DispatchQueue.main.async { replyHandler(nil, "photos off") }
                }
                PHPhotoLibrary.shared().performChanges({
                    PHAssetCreationRequest.forAsset().addResource(with: .photo, data: jpg, options: nil)
                }, completionHandler: { ok, _ in
                    DispatchQueue.main.async { replyHandler(ok ? true : nil, ok ? nil : "not saved") }
                })
            }
        default:
            replyHandler(nil, "unknown")
        }
    }

    // MARK: Links that leave RubesCast open in Safari

    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                 decisionHandler: @escaping @MainActor @Sendable (WKNavigationActionPolicy) -> Void) {
        guard let url = action.request.url, action.targetFrame?.isMainFrame ?? true else { return decisionHandler(.allow) }
        if url.host == Self.home.host || url.scheme == "about" || url.scheme == "blob" { return decisionHandler(.allow) }
        if action.navigationType == .linkActivated { UIApplication.shared.open(url) }
        decisionHandler(.cancel)
    }

    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                 for action: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        if let url = action.request.url, ["http", "https"].contains(url.scheme ?? "") { UIApplication.shared.open(url) }
        return nil
    }

    func webView(_ webView: WKWebView, requestMediaCapturePermissionFor origin: WKSecurityOrigin,
                 initiatedByFrame frame: WKFrameInfo, type: WKMediaCaptureType,
                 decisionHandler: @escaping @MainActor @Sendable (WKPermissionDecision) -> Void) {
        decisionHandler(origin.host == Self.home.host ? .grant : .deny)
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        depth.stop()
        webView.reload()
    }
}
