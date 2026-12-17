package demo.nativejar.files;

import dev.rjc.rust.primitive.slice.SliceMutU8;
import dev.rjc.rust.primitive.slice.SliceU8;

public final class StreamFormsApp {
    private StreamFormsApp() {}

    public static void main(String[] arguments) {
        System.out.println(StreamForms.sum(bytes("1\n22\r\n\nx\n-5")) + " " + StreamForms.sum(bytes("")));
        for (long room : new long[] {1, 7, 8192}) {
            byte[] out = new byte[26];
            long count = StreamForms.through(bytes("abcdefghijklmnopqrstuvwxyz"), SliceMutU8.of(out), room);
            System.out.println(count + " " + new String(out, java.nio.charset.StandardCharsets.US_ASCII));
        }
        System.out.println(StreamForms.seeks(bytes("hello")) + " " + StreamForms.lines(6));
    }

    private static SliceU8 bytes(String text) {
        return SliceU8.of(text.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }
}
