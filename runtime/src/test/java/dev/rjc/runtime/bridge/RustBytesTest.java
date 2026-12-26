package dev.rjc.runtime.bridge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.BufferUnderflowException;
import org.junit.jupiter.api.Test;

class RustBytesTest {
    private static byte[] written(RustBytes out) {
        var slice = out.slice();
        byte[] bytes = new byte[(int) slice.len()];
        for (int index = 0; index < bytes.length; index++) bytes[index] = slice.get(index).unwrap();
        return bytes;
    }

    @Test
    void whatIsWrittenIsRead() {
        var out = new RustBytes();
        double[] many = new double[1000];
        for (int index = 0; index < many.length; index++) many[index] = index / 3.0;
        out.putBoolean(true);
        out.putByte((byte) -1);
        out.putText("z\u00e9\ud83c\udf33");
        out.putAll(many);
        out.putAll(new boolean[] {true, false});
        out.putAll(new byte[] {1, -2});
        out.putAll(new short[] {-300});
        out.putAll(new char[] {'x', '\uffff'});
        out.putAll(new int[0]);
        out.putAll(new long[] {Long.MIN_VALUE});
        out.putAll(new float[] {Float.NaN, -0f});
        out.expect(1, 4);
        out.putChar('q');
        out.putShort((short) -5);
        out.putInt(-6);
        out.putLong(1L << 40);
        out.putFloat(1.5f);
        out.putDouble(-2.5);
        var in = new RustBytes(written(out));
        assertTrue(in.getBoolean());
        assertEquals(-1, in.getByte());
        assertEquals("z\u00e9\ud83c\udf33", in.getText());
        assertArrayEquals(many, in.getDoubles());
        assertArrayEquals(new boolean[] {true, false}, in.getBooleans());
        assertArrayEquals(new byte[] {1, -2}, in.getBytes());
        assertArrayEquals(new short[] {-300}, in.getShorts());
        assertArrayEquals(new char[] {'x', '\uffff'}, in.getChars());
        assertArrayEquals(new int[0], in.getInts());
        assertArrayEquals(new long[] {Long.MIN_VALUE}, in.getLongs());
        assertArrayEquals(new float[] {Float.NaN, -0f}, in.getFloats());
        assertEquals('q', in.getChar());
        assertEquals(-5, in.getShort());
        assertEquals(-6, in.getInt());
        assertEquals(1L << 40, in.getLong());
        assertEquals(1.5f, in.getFloat());
        assertEquals(-2.5, in.getDouble());
        assertThrows(BufferUnderflowException.class, in::getByte);
    }

    @Test
    void numbersHaveTheLowestByteFirstAndALengthIsChecked() {
        var out = new RustBytes();
        out.putInt(0x01020304);
        assertArrayEquals(new byte[] {4, 3, 2, 1}, written(out));
        assertThrows(BufferUnderflowException.class, () -> new RustBytes(new byte[] {9, 0, 0, 0, 1}).getInts());
        assertThrows(BufferUnderflowException.class, () -> new RustBytes(new byte[] {-1, -1, -1, -1}).getText());
    }
}
