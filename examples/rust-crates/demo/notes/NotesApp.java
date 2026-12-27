package demo.notes;

import java.util.Arrays;

/** Java that uses crates of crates.io through a Rust file: {@code rjc run NotesApp.java notes.rs}. */
public final class NotesApp {
    private NotesApp() {}

    public static void main(String[] args) {
        String[] tags = Notes.tags("Buy #milk and #bread, at the market");
        System.out.println(Arrays.toString(tags));
        String json = Notes.toJson(new Note("shopping", 3, tags));
        System.out.println(json);
        System.out.println(Notes.fromJson(json).title());
        try {
            Notes.fromJson("{\"title\": 1}");
        } catch (RuntimeException wrong) {
            System.out.println(wrong.getMessage());
        }
    }
}
