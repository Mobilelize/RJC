import dev.rjc.runtime.RjcBuffer;

class OwnershipDemo {
    void check(boolean releaseEarly) {
        var buffer = new RjcBuffer(4);
        if (releaseEarly) {
            buffer.close();
        }
        buffer.writeInt(0, 42);
        buffer.close();
    }
}
