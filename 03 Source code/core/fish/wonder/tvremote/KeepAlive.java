package fish.wonder.tvremote;

/** Keeps the TV on the network: a little traffic so the Wi-Fi never dozes, and a restart of the Wi-Fi if it drops. */
final class KeepAlive {
    interface Radio {
        /** True when a cable carries the network, so the Wi-Fi is none of our business. */
        boolean wired();

        /** True when the router answers. */
        boolean reaches();

        /** Asks the Wi-Fi to join its network again. */
        void rejoin();

        /** Turns the Wi-Fi off or on. */
        void power(boolean on);
    }

    private static final int REJOIN = 2, RESTART = 5;

    private final Platform os;
    private final Radio radio;
    private int misses, waits, backoff = 1;
    private boolean everWorked;

    KeepAlive(Platform os, Radio radio) {
        this.os = os;
        this.radio = radio;
    }

    void runForever(long beat, long settle) throws InterruptedException {
        if (!radio.wired()) radio.power(true); // in case we were stopped halfway through a restart
        while (true) {
            check(settle);
            Thread.sleep(beat);
        }
    }

    /** One look at the network. Misses have to add up before anything is touched. */
    void check(long settle) throws InterruptedException {
        if (radio.reaches()) {
            if (misses >= REJOIN) os.log("network is back", null);
            everWorked = true;
            misses = 0;
            waits = 0;
            backoff = 1;
            return;
        }
        misses++;
        if (!everWorked || radio.wired()) return; // some routers never answer: then there is nothing to go by
        if (misses == REJOIN) {
            os.log("network lost, joining again", null);
            radio.rejoin();
        } else if (misses >= RESTART && --waits <= 0) {
            os.log("network still lost, restarting the Wi-Fi", null);
            radio.power(false);
            try {
                Thread.sleep(settle);
            } finally {
                radio.power(true); // never leave it off
            }
            backoff = Math.min(backoff * 2, 60);
            waits = 3 * backoff; // the router itself may be off, so try less and less often
        }
    }
}
