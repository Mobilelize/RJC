package dev.rjc.examples;

import dev.rjc.runtime.RjcOwnedBuffer;

public final class OwnedBufferExample {
    public static void main(String[] args) {
        try (var original = new RjcOwnedBuffer(4)) {
            try (var view = original.borrow(true)) {
                view.writeInt(0, 42);
            }
            try (var transferred = original.move()) {
                System.out.println(transferred.readInt(0));
            }
        }
    }
}
