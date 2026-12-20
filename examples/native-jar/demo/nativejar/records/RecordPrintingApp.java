package demo.nativejar.records;

public final class RecordPrintingApp {
    private RecordPrintingApp() {}

    public static void main(String[] arguments) {
        System.out.println(RecordPrinting.plain(2.5f, -1f) + " " + RecordPrinting.plain(0f, 1e-7f));
        System.out.println(RecordPrinting.nested(3) + " " + RecordPrinting.nested(-7) + " " + RecordPrinting.hashed(3) + " " + RecordPrinting.hashed(-8));
    }
}
