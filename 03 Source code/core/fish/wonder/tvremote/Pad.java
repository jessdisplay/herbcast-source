package fish.wonder.tvremote;

/** A pretend plug-in remote. The TV and every app on it see it as a real one, even apps that ignore presses made by software. */
final class Pad {
    static final String NAME = "TV Remote Pad";

    /** Each button's place in the pretend remote, from 1. */
    private static final int[] KEYS = {19, 20, 21, 22, 23, 4, 85, 89, 90}, USAGES = {0x42, 0x43, 0x44, 0x45, 0x41, 0x224, 0xcd, 0xb4, 0xb3};

    private Pad() { }

    static int place(int key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i] == key) return i + 1;
        return 0;
    }

    static String register() {
        StringBuilder b = new StringBuilder("5,12,9,1,161,1,21,1,37,").append(KEYS.length); // consumer control, one button at a time
        for (int u : USAGES) b.append(",10,").append(u & 255).append(',').append(u >> 8);
        b.append(",117,8,149,1,129,0,192");
        return "{\"id\":1,\"command\":\"register\",\"name\":\"" + NAME + "\",\"vid\":6353,\"pid\":11328,\"descriptor\":[" + b + "]}\n";
    }

    /** Holds down the button in this place, or lets go when it is 0. */
    static String report(int place) { return "{\"id\":1,\"command\":\"report\",\"report\":[" + place + "]}\n"; }
}
