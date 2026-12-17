package dev.rjc.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.rjc.runtime.support.AbsolutePath;
import dev.rjc.runtime.support.OsText;
import dev.rjc.runtime.support.PathParts;
import dev.rjc.rust.std.path.Component;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;

/**
 * Paths by the rules of Unix, on every system. The inputs and the expected values are those of Rust's own tests,
 * library/std/tests/path.rs of rust-src 1.94.1 (test_decompositions_unix, test_push, test_set_file_name, test_set_extension,
 * test_add_extension, test_unix_absolute), MIT or Apache-2.0, by the Rust project's developers. The rules of Windows are in
 * RustPathTest, which compares with rustc.
 */
class PathPartsTest {
    /** Path, components, has_root, is_absolute, parent, file_name, file_stem, extension, file_prefix. */
    private static final String[][] DECOMPOSED = {
            {"", "", "false", "false", null, null, null, null, null},
            {"foo", "foo", "false", "false", "", "foo", "foo", null, "foo"},
            {"/", "/", "true", "true", null, null, null, null, null},
            {"/foo", "/ foo", "true", "true", "/", "foo", "foo", null, "foo"},
            {"foo/", "foo", "false", "false", "", "foo", "foo", null, "foo"},
            {"/foo/", "/ foo", "true", "true", "/", "foo", "foo", null, "foo"},
            {"foo/bar", "foo bar", "false", "false", "foo", "bar", "bar", null, "bar"},
            {"/foo/bar", "/ foo bar", "true", "true", "/foo", "bar", "bar", null, "bar"},
            {"///foo///", "/ foo", "true", "true", "/", "foo", "foo", null, "foo"},
            {"///foo///bar", "/ foo bar", "true", "true", "///foo", "bar", "bar", null, "bar"},
            {"./.", ".", "false", "false", "", null, null, null, null},
            {"/..", "/ ..", "true", "true", "/", null, null, null, null},
            {"../", "..", "false", "false", "", null, null, null, null},
            {"foo/.", "foo", "false", "false", "", "foo", "foo", null, "foo"},
            {"foo/..", "foo ..", "false", "false", "foo", null, null, null, null},
            {"foo/./", "foo", "false", "false", "", "foo", "foo", null, "foo"},
            {"foo/./bar", "foo bar", "false", "false", "foo", "bar", "bar", null, "bar"},
            {"foo/../", "foo ..", "false", "false", "foo", null, null, null, null},
            {"foo/../bar", "foo .. bar", "false", "false", "foo/..", "bar", "bar", null, "bar"},
            {"./a", ". a", "false", "false", ".", "a", "a", null, "a"},
            {".", ".", "false", "false", "", null, null, null, null},
            {"./", ".", "false", "false", "", null, null, null, null},
            {"a/b", "a b", "false", "false", "a", "b", "b", null, "b"},
            {"a//b", "a b", "false", "false", "a", "b", "b", null, "b"},
            {"a/./b", "a b", "false", "false", "a", "b", "b", null, "b"},
            {"a/b/c", "a b c", "false", "false", "a/b", "c", "c", null, "c"},
            {".foo", ".foo", "false", "false", "", ".foo", ".foo", null, ".foo"},
            {"a/.foo", "a .foo", "false", "false", "a", ".foo", ".foo", null, ".foo"},
            {"a/.rustfmt.toml", "a .rustfmt.toml", "false", "false", "a", ".rustfmt.toml", ".rustfmt", "toml", ".rustfmt"},
            {"a/.x.y.z", "a .x.y.z", "false", "false", "a", ".x.y.z", ".x.y", "z", ".x"},
    };
    /** Path, what is pushed, the result. */
    private static final String[][] PUSHED = {
            {"", "foo", "foo"},
            {"foo", "bar", "foo/bar"},
            {"foo/", "bar", "foo/bar"},
            {"foo//", "bar", "foo//bar"},
            {"foo/.", "bar", "foo/./bar"},
            {"foo./.", "bar", "foo././bar"},
            {"foo", "", "foo/"},
            {"foo", ".", "foo/."},
            {"foo", "..", "foo/.."},
            {"foo", "/", "/"},
            {"/foo/bar", "/", "/"},
            {"/foo/bar", "/baz", "/baz"},
            {"/foo/bar", "./baz", "/foo/bar/./baz"},
    };
    private static final String[][] NAMED = {
            {"foo", "foo", "foo"},
            {"foo", "bar", "bar"},
            {"foo", "", ""},
            {"", "foo", "foo"},
            {".", "foo", "./foo"},
            {"foo/", "bar", "bar"},
            {"foo/.", "bar", "bar"},
            {"..", "foo", "../foo"},
            {"foo/..", "bar", "foo/../bar"},
            {"/", "foo", "/foo"},
    };
    /** Path, the extension, the result, whether there was a name. */
    private static final String[][] EXTENDED = {
            {"foo", "txt", "foo.txt", "true"},
            {"foo.bar", "txt", "foo.txt", "true"},
            {"foo.bar.baz", "txt", "foo.bar.txt", "true"},
            {".test", "txt", ".test.txt", "true"},
            {"foo.txt", "", "foo", "true"},
            {"foo", "", "foo", "true"},
            {"", "foo", "", "false"},
            {".", "foo", ".", "false"},
            {"foo/", "bar", "foo.bar", "true"},
            {"foo/.", "bar", "foo.bar", "true"},
            {"..", "foo", "..", "false"},
            {"foo/..", "bar", "foo/..", "false"},
            {"/", "foo", "/", "false"},
    };
    private static final String[][] ADDED = {
            {"foo", "txt", "foo.txt", "true"},
            {"foo.bar", "txt", "foo.bar.txt", "true"},
            {"foo.bar.baz", "txt", "foo.bar.baz.txt", "true"},
            {".test", "txt", ".test.txt", "true"},
            {"foo.txt", "", "foo.txt", "true"},
            {"foo", "", "foo", "true"},
            {"", "foo", "", "false"},
            {".", "foo", ".", "false"},
            {"foo/", "bar", "foo.bar", "true"},
            {"foo/.", "bar", "foo.bar", "true"},
            {"..", "foo", "..", "false"},
            {"foo/..", "bar", "foo/..", "false"},
            {"/", "foo", "/", "false"},
            {"/foo.ext////", "bar", "/foo.ext.bar", "true"},
    };

    @Test void decomposed() {
        for (String[] row : DECOMPOSED) {
            String path = row[0];
            var parts = new ArrayList<String>();
            PathParts walk = new PathParts(path, false);
            for (Component part = walk.next(); part != null; part = walk.next()) parts.add(part.isRootDir() ? "/" : part.asOsStr().text());
            assertEquals(row[1], String.join(" ", parts), path);
            var back = new ArrayList<String>();
            walk = new PathParts(path, false);
            for (Component part = walk.nextBack(); part != null; part = walk.nextBack()) back.add(0, part.isRootDir() ? "/" : part.asOsStr().text());
            assertEquals(parts, back, path);
            assertEquals(row[2], String.valueOf(new PathParts(path, false).hasRoot()), path);
            assertEquals(row[3], String.valueOf(new PathParts(path, false).isAbsolute()), path);
            assertEquals(row[4], PathParts.parent(path, false), path);
            String name = PathParts.fileName(path, false);
            assertEquals(row[5], name, path);
            if (name == null) continue;
            int stem = PathParts.stem(name);
            assertEquals(row[6], name.substring(0, stem), path);
            assertEquals(row[7], stem == name.length() ? null : name.substring(stem + 1), path);
            assertEquals(row[8], PathParts.filePrefix(name), path);
        }
    }

    @Test void changed() {
        for (String[] row : PUSHED) {
            OsText made = new OsText(row[0]);
            PathParts.push(made, row[1], false);
            assertEquals(row[2], made.text, row[0] + " push " + row[1]);
        }
        for (String[] row : NAMED) {
            OsText made = new OsText(row[0]);
            PathParts.setFileName(made, row[1], false);
            assertEquals(row[2], made.text, row[0] + " name " + row[1]);
        }
        for (String[] row : EXTENDED) {
            OsText made = new OsText(row[0]);
            assertEquals(row[3], String.valueOf(PathParts.extension(made, row[1], false, false)), row[0]);
            assertEquals(row[2], made.text, row[0] + " extension " + row[1]);
        }
        for (String[] row : ADDED) {
            OsText made = new OsText(row[0]);
            assertEquals(row[3], String.valueOf(PathParts.extension(made, row[1], true, false)), row[0]);
            assertEquals(row[2], made.text, row[0] + " added extension " + row[1]);
        }
    }

    @Test void absolute() {
        String[][] cases = {{"a/b", "/pwd/a/b"}, {"/a/b/c", "/a/b/c"}, {"/a//b/c", "/a/b/c"}, {"//a/b/c", "//a/b/c"}, {"///a/b/c", "/a/b/c"}, {"/a/b/c/", "/a/b/c/"},
            {"/a/./b/../c/.././..", "/a/b/../c/../.."}, {"./a", "/pwd/a"}, {"../a", "/pwd/../a"}};
        for (String[] row : cases) assertEquals(row[1], AbsolutePath.unix(row[0], "/pwd"), row[0]);
    }

    /** The rules of Windows with a current directory that is given, so that the test does not depend on the disk it runs from. */
    @Test void absoluteOnWindows() {
        String[][] cases = {{"a", "D:\\x\\y\\a"}, {"D:a", "D:\\x\\y\\a"}, {"d:..", "D:\\x"}, {"\\a", "D:\\a"}, {"..\\..\\..", "D:\\"}, {"C:/a", "C:\\a"}};
        for (String[] row : cases) assertEquals(row[1], AbsolutePath.windows(row[0], "D:\\x\\y"), row[0]);
        assertEquals("\\\\s\\h\\a", AbsolutePath.windows("\\a", "\\\\s\\h\\x"));
        assertEquals("\\\\s\\h\\x\\a", AbsolutePath.windows("a", "\\\\s\\h\\x"));
    }
}
