package dev.rjc.runtime.support;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.slice.SliceU8;
import dev.rjc.rust.std.io.BufReader;
import dev.rjc.rust.std.io.Cursor;
import dev.rjc.rust.std.io.IoError;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The short way of read_line against the general one: the same text, capacity, answer and place in the reader. */
class ReadLineTest {
    private static String shown(Result<Long, IoError> result) {
        return result.isOk() ? "Ok " + result.unwrap() : "Err " + result.unwrapErr();
    }

    @Test
    void everyLineAsTheGeneralWayReadsIt() {
        byte[][] pieces = {{'\n'}, {'a'}, {'b', 'c'}, {'\r', '\n'}, {(byte) 0xc3, (byte) 0xa9}, {(byte) 0xe2, (byte) 0x82, (byte) 0xac}, {(byte) 0xf0, (byte) 0x9f, (byte) 0x98, (byte) 0x80}, {(byte) 0x80}, {(byte) 0xc3}};
        var random = new Random(14);
        for (int round = 0; round < 40_000; round++) {
            var bytes = new java.io.ByteArrayOutputStream();
            int kinds = 1 + random.nextInt(pieces.length);
            for (int left = random.nextInt(25); left > 0; left--) bytes.writeBytes(pieces[random.nextInt(kinds)]);
            byte[] data = bytes.toByteArray();
            int room = 1 + random.nextInt(30);
            var one = new BufReader<>(room, new Cursor<>(new SliceU8(data, 0, data.length)));
            var other = new BufReader<>(room, new Cursor<>(new SliceU8(data, 0, data.length)));
            var cursor = new Cursor<>(new SliceU8(data, 0, data.length));
            RustString short_ = new RustString(), general = new RustString(), direct = new RustString();
            for (int line = 0; line < 27; line++) {
                String expected = shown(Streams.appendTo(general, held -> Streams.readUntil(other, (byte) '\n', held)));
                assertEquals(expected, shown(one.readLine(short_)));
                assertEquals(expected, shown(cursor.readLine(direct)));
                assertEquals(general.asStr(), short_.asStr());
                assertEquals(general.asStr(), direct.asStr());
                assertEquals(other.streamPosition().unwrap(), one.streamPosition().unwrap());
                assertEquals(general.capacity(), short_.capacity());
                if (random.nextBoolean()) {
                    general.clear();
                    short_.clear();
                    direct.clear();
                }
            }
        }
    }
}
