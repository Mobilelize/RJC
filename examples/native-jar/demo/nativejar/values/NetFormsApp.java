package demo.nativejar.values;

/** Runs {@link NetForms}. */
public final class NetFormsApp {
    private NetFormsApp() {}

    public static void main(String[] args) {
        int[] addresses = {0, 0x7f000001, 0x0a010203, 0xac100001, 0xac200001, 0xc0a80101, 0xa9fe0001, 0xe0000001, -1, 0xc0000201, 0xcb007105};
        for (int bits : addresses) {
            System.out.println(NetForms.kinds(bits) + " " + NetForms.parts(bits, (char) 65534, 3) + " " + NetForms.parts(bits, (char) 80, -2));
        }
        for (String text : new String[] {"10.1.2.3", "10.1.3.3", "10.1.2.255", "010.1.2.3", "", "10.1.2"}) {
            System.out.println(NetForms.inNetwork(text, "10.1.2.0", 24) + " " + NetForms.inNetwork(text, "10.0.0.0", 8) + " " + NetForms.inNetwork(text, "1.2.3.4", 0));
        }
        for (String text : new String[] {"::", "::1", "fe80::1", "fc00::5:0", "ff02::2", "1:2:3:4:5:6:7:8", "::ffff:1.2.3.4", "1::2::3", "ffff:ffff:ffff:ffff:ffff:ffff:ffff:ffff"}) {
            System.out.println(NetForms.version6(text));
        }
        for (String text : new String[] {"1.2.3.4:80", "[::1]:80", "[fe80::1%7]:65535", "[::1%]:1", "1.2.3.4"}) {
            for (String to : new String[] {"9.8.7.6", "fe80::2", "::ffff:1.2.3.4", "?"}) System.out.println(NetForms.moved(text, to, (char) 443));
        }
    }
}
