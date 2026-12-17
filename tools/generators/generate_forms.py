"""One list for a family whose Java members and native forms stand side by side.

`Forms.add` takes the Rust items, the Java declaration with its body and, where native code can call it, the Rust wrapper's
parameters, result and body. It makes the `generate_cases.Member` and the `families.Row`, and the further overloads that Java
needs where Rust has one function for `AsRef<Path>`: those share the row, which is generic over what it is given.

The families of files use it: generate_path.py, generate_stream.py, generate_fs.py and generate_env.py.
Called by the generators; it has no command line of its own.
"""

import re

from generate_cases import Member
import generate_families as families

AS_PATH = "Rust takes every type that is AsRef<Path>: a String or a Path here, and a PathBuf by its asPath"
AS_PATHS = "Rust takes every type that is AsRef<Path>: two Strings or two Paths here, and a PathBuf by its asPath"
AS_OS = "Rust takes every type that is AsRef<OsStr>: a String or an OsStr here"
LOSSY = "Rust returns a Cow, borrowed when nothing is replaced; either is the text, a Java String here"


def result(value="()"):
    """Rust's io::Result."""
    return f"core::result::Result<{value}, std::io::Error>"


class Forms:
    """The members and the rows of the classes of one family."""

    def __init__(self, module, types):
        self.module, self.types = module, types         # Java class -> Rust name in the module
        self.members, self.texts, self.rows = [], {java: [] for java in types}, []

    def rust(self, java):
        return f"{self.module}{self.types[java]}"

    def add(self, java, ids, declaration, body, native=None, adapted="", part="", instance="", moves=False, fallible=True, generics=(), overloads=(),
            visibility="public "):
        """`ids`: the function's name in Rust, an id with ::, or several. `native`: (parameters, result, body).
        `overloads`: (parameters, arguments) of further Java methods that call this one."""
        given = [ids] if isinstance(ids, str) else list(ids)
        identifiers = tuple(identifier if "::" in identifier else f"{self.rust(java)}::{identifier}" for identifier in given)
        if not part and not identifiers[0].startswith("std::"):
            part = self.rust(java)                      # a trait of core or alloc, for this type
        owned = "an owned Rust String is a RustString"
        if "RustString" in declaration.replace(" from", "") and owned not in adapted:
            adapted = f"{adapted}; {owned}" if adapted else owned
        member = Member(identifiers, visibility + declaration, body or "", adapted, part, instance)
        self.members.append(member)
        # A function that a trait requires has no body.
        self.texts[java].append(member.java() if body is not None else member.java().replace(" {\n        \n    }\n", ";\n"))
        for parameters, arguments in overloads:
            self.texts[java].append(self.overload(java, declaration, parameters, arguments, visibility))
        if native:
            name, count, receiver = self.called(java, declaration)
            self.row(java, name, native[0], native[1], native[2], count, receiver, moves, fallible, generics)

    @staticmethod
    def called(java, declaration):
        """The name of a Java method, its number of parameters and whether it has a receiver."""
        head = re.sub(r"@\w+(?:\([^)]*\))? ", "", declaration)
        name = re.search(r"(\w+)\(", head).group(1)
        inside, depth, count = head[head.index("(") + 1:head.rindex(")")].strip(), 0, 0
        for letter in inside:
            depth += (letter == "<") - (letter == ">")
            count += letter == "," and depth == 0
        return "<init>" if name == java else name, count + bool(inside), name != java and "static" not in head.split("(")[0].split()

    def row(self, java, name, inputs, output, code, count, receiver, moves=False, fallible=True, generics=()):
        again = any(row.java_name == name and row.java_class == f"dev.rjc.rust.{java}" for row in self.rows)
        rust = f"__rjc_{java.lower()}_{name.lower().strip('<>')}" + (f"_{count}" if again else "")
        self.rows.append(families.Row(f"dev.rjc.rust.{java}", name, count, receiver, fallible, rust,
                                      families.wrapper(rust, list(generics), list(inputs), output, code, fallible), moves))

    def same(self, java, source, *names, rows=None):
        """Rows of a class that writes methods of its interface again: the Rust functions are the interface's."""
        for row in [row for row in rows or self.rows if row.java_class == f"dev.rjc.rust.{source}" and row.java_name in names]:
            self.rows.append(families.Row(f"dev.rjc.rust.{java}", row.java_name, row.parameters, row.receiver, row.fallible, row.rust_name, "", row.moves))

    @staticmethod
    def overload(java, declaration, parameters, arguments, visibility):
        head = declaration.split("(", 1)[0]
        name = head.split()[-1]
        call = f"this({arguments});" if name == java else f"{'' if 'void' in head.split() else 'return '}{name}({arguments});"
        return f"    /** As the other {name}. */\n    {visibility}{head}({parameters}) {{\n        {call}\n    }}\n\n"

    def plain(self, java, text):
        """Java that stands for no Rust item."""
        self.texts[java].append(text.strip("\n") + "\n\n")

    def body(self, java):
        return "".join(self.texts[java]).rstrip("\n")
