package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeSignature;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import static dev.rjc.compiler.nativebridge.NativeIr.*;

/** Renders checked region operations without inspecting Java syntax or javac symbols. */
final class RustRegionSource {
    private RustRegionSource() {}

    /** The slot of a String or array result and its take export; appended when a method returns one. */
    static final String TEXT = """
            // The UTF-8 of the String a native method returned, or the bytes of its array, until the
            // binding takes them. The export returns the length; the binding then calls rjc_text_take
            // on the same thread, before any other native method of the library can run there.
            thread_local! {
                static __RJC_TEXT: core::cell::RefCell<Vec<u8>> = const { core::cell::RefCell::new(Vec::new()) };
            }

            #[allow(dead_code)]
            fn __rjc_text_put(text: String) -> i64 {
                let length = text.len() as i64;
                __RJC_TEXT.with(|slot| *slot.borrow_mut() = text.into_bytes());
                length
            }

            /** The elements of an array result, as their bytes in the machine's order; returns how many there are. */
            #[allow(dead_code)]
            fn __rjc_array_put<T: Copy>(values: Vec<T>) -> i64 {
                let count = values.len() as i64;
                // Safety: T is a Java primitive (an integer, a float or a bool): every byte of it is initialized.
                let bytes = unsafe { core::slice::from_raw_parts(values.as_ptr().cast::<u8>(), core::mem::size_of_val(values.as_slice())) };
                __RJC_TEXT.with(|slot| *slot.borrow_mut() = bytes.to_vec());
                count
            }

            /**
             * Copies the waiting UTF-8 to dest, at most len bytes, and frees it. Returns the bytes copied.
             */
            // Safety: the binding passes memory for len bytes that nothing else uses during the call.
            #[no_mangle]
            pub unsafe extern "C" fn rjc_text_take(dest: *mut u8, len: i64) -> i64 {
                let bytes = __RJC_TEXT.with(|slot| core::mem::take(&mut *slot.borrow_mut()));
                let count = bytes.len().min(len.max(0) as usize);
                if count > 0 {
                    unsafe { core::ptr::copy_nonoverlapping(bytes.as_ptr(), dest, count) };
                }
                count as i64
            }
            """;

    /**
     * A Java exception raised by native code, with the operands its message needs. The Java
     * binding constructs the exception from the status and payload; the method is not re-run.
     * Status values match {@link NativeSignature}.
     */
    static final String FAULTS = """

            #[allow(dead_code)]
            #[derive(Clone, Copy, Debug, PartialEq, Eq)]
            pub enum JavaFault {
                DivideByZero,
                IndexOutOfBounds(i32, i32),
                NegativeArraySize(i32),
                // A bad index of a java.lang.String, its length in UTF-16 units, and whether all its characters are Latin-1.
                StringIndexOutOfBounds(i32, i32, bool),
                // A bad range of String.substring: begin, end, the length in UTF-16 units, and whether the call had one argument.
                StringRangeOutOfBounds(i32, i32, i32, bool),
                OutOfMemory(i64),
                Overflow(i64),
                Panic,
            }

            /** SharedIds.row: one load finds the generation and the row plus 1 of a slot; 0 is no element. */
            #[allow(dead_code)]
            #[inline(always)]
            fn __rjc_ids_row(slots: &[i64], key: i64) -> i32 {
                match slots.get(key as u32 as usize) {
                    Some(&entry) if (entry ^ key) as u64 >> 32 == 0 => entry as i32 - 1,
                    _ => -1,
                }
            }

            /** SharedIds.key. */
            #[allow(dead_code)]
            #[inline(always)]
            fn __rjc_ids_key(keys: &[i64], row: i32) -> Result<i64, JavaFault> {
                keys.get(row as usize).copied().ok_or(JavaFault::IndexOutOfBounds(row, keys.len() as i32))
            }

            /**
             * new T[size] with a length known only when it runs: Java's checks, a negative length first,
             * then the memory, which Rust's vec! would abort on. Every element is zero; the elements of
             * an array of records are all written before any is read (the frontend proves it).
             */
            #[allow(dead_code)]
            fn __rjc_new_array<T: Clone>(size: i32, zero: T) -> Result<Vec<T>, JavaFault> {
                if size < 0 {
                    return Err(JavaFault::NegativeArraySize(size));
                }
                let count = size as usize;
                let mut values = Vec::<T>::new();
                if values.try_reserve_exact(count).is_err() {
                    return Err(JavaFault::OutOfMemory((count as i64).checked_mul(std::mem::size_of::<T>() as i64).unwrap_or(-1)));
                }
                values.resize(count, zero);
                Ok(values)
            }

            /** f(x)[i]: an element of an array that has no name, with Java's check of the index. */
            #[allow(dead_code)]
            #[inline(always)]
            fn __rjc_at<T: Copy, A: AsRef<[T]>>(values: A, index: i32) -> Result<T, JavaFault> {
                let values = values.as_ref();
                values.get(index as usize).copied().ok_or(JavaFault::IndexOutOfBounds(index, values.len() as i32))
            }

            /** f(x).length. */
            #[allow(dead_code)]
            #[inline(always)]
            fn __rjc_length<T, A: AsRef<[T]>>(values: A) -> i32 {
                values.as_ref().len() as i32
            }

            /** The check of SharedArray.pair, with its message. */
            #[allow(dead_code)]
            #[inline(always)]
            fn __rjc_distinct(first: i32, second: i32) -> Result<(), JavaFault> {
                assert!(first != second, "a pair of elements needs two different indexes");
                Ok(())
            }

            /**
             * Calls a Rust library function that may panic. The panic is not caught here: it
             * unwinds, as in Rust, to __rjc_guard at the exported function. Catching at every
             * call kept rustc from inlining an element access into its loop (measured,
             * docs/BENCHMARK-RESULTS.md).
             */
            #[allow(dead_code)]
            #[inline(always)]
            fn __rjc_catch<T>(body: impl FnOnce() -> T) -> Result<T, JavaFault> {
                Ok(body())
            }

            /**
             * The body of an exported function that may fail. A panic stops here and becomes a
             * fault, so it never unwinds into the JVM; the panic message is not carried. A fault
             * raised by a closure (__rjc_raise) arrives here too and is returned as it is.
             */
            #[allow(dead_code)]
            #[inline]
            fn __rjc_guard<T>(body: impl FnOnce() -> Result<T, JavaFault>) -> Result<T, JavaFault> {
                static QUIET: std::sync::Once = std::sync::Once::new();
                QUIET.call_once(|| std::panic::set_hook(Box::new(|_| {})));
                match std::panic::catch_unwind(std::panic::AssertUnwindSafe(body)) {
                    Ok(result) => result,
                    Err(payload) if payload.is::<RjcRefused>() => Err(RJC_REFUSED.take().unwrap_or(JavaFault::Panic)),
                    Err(payload) => Err(payload.downcast::<JavaFault>().map_or(JavaFault::Panic, |fault| *fault)),
                }
            }

            /**
             * The value of a closure body that may fail. A closure cannot return from the function
             * around it, so a fault unwinds, as a Java exception does, to the __rjc_catch of the
             * Rust library function that called the closure; that function returns the fault.
             * No panic hook runs and nothing else is called on the way.
             */
            #[allow(dead_code)]
            fn __rjc_raise<T>(result: Result<T, JavaFault>) -> T {
                match result {
                    Ok(value) => value,
                    Err(fault) => std::panic::resume_unwind(Box::new(fault)),
                }
            }

            /**
             * A refused allocation that unwinds to __rjc_guard, from a function whose loop must have no other
             * way out: a return of the fault can make a queue's loop a third slower (docs/BENCHMARK-RESULTS.md). There may
             * be no memory left, so the fault is kept for the thread and the payload has no size, which allocates nothing.
             */
            #[allow(dead_code)]
            #[cold]
            #[inline(never)]
            fn __rjc_refuse(fault: JavaFault) -> ! {
                RJC_REFUSED.set(Some(fault));
                std::panic::resume_unwind(Box::new(RjcRefused))
            }
            struct RjcRefused;
            thread_local! { static RJC_REFUSED: std::cell::Cell<Option<JavaFault>> = const { std::cell::Cell::new(None) }; }

            /**
             * Reserves room before a Vec function that would otherwise allocate inside std, where a
             * failed allocation aborts the process. The growth rule is the one the function uses.
             * A size Rust rejects as "capacity overflow" is a panic; any other failure is out of memory.
             */
            #[allow(dead_code)]
            fn __rjc_reserve<T>(vector: &mut Vec<T>, additional: usize, exact: bool) -> Result<(), JavaFault> {
                let result = if exact { vector.try_reserve_exact(additional) } else { vector.try_reserve(additional) };
                result.map_err(|_| {
                    let bytes = vector.len().checked_add(additional)
                        .and_then(|count| count.checked_mul(std::mem::size_of::<T>()));
                    match bytes {
                        Some(bytes) if bytes <= isize::MAX as usize => JavaFault::OutOfMemory(bytes as i64),
                        _ => JavaFault::Panic,
                    }
                })
            }

            /**
             * The outcome of a try_reserve made before a collection function that would otherwise
             * allocate inside std (VecDeque, BinaryHeap), by the rule that function grows by. A
             * size Rust rejects as "capacity overflow" is a panic; any other failure is out of memory.
             */
            #[allow(dead_code)]
            fn __rjc_reserved<T>(length: usize, additional: usize,
                    result: Result<(), std::collections::TryReserveError>) -> Result<(), JavaFault> {
                result.map_err(|_| {
                    let bytes = length.checked_add(additional)
                        .and_then(|count| count.checked_mul(std::mem::size_of::<T>()));
                    match bytes {
                        Some(bytes) if bytes <= isize::MAX as usize => JavaFault::OutOfMemory(bytes as i64),
                        _ => JavaFault::Panic,
                    }
                })
            }

            /**
             * The start and end core::slice::range gives a range of a collection of `length`, or None
             * where it panics (an end past the length, a start after the end, an overflowing bound),
             * so a wrapper reserves only for a range Rust accepts.
             */
            #[allow(dead_code)]
            fn __rjc_range(range: (std::ops::Bound<usize>, std::ops::Bound<usize>), length: usize) -> Option<(usize, usize)> {
                let end = match range.1 { std::ops::Bound::Included(end) => end.checked_add(1)?, std::ops::Bound::Excluded(end) => end, std::ops::Bound::Unbounded => length };
                let start = match range.0 { std::ops::Bound::Included(start) => start, std::ops::Bound::Excluded(start) => start.checked_add(1)?, std::ops::Bound::Unbounded => 0 };
                if start > end || end > length { None } else { Some((start, end)) }
            }

            /** The same for a String, whose bytes grow as a Vec<u8>. */
            #[allow(dead_code)]
            fn __rjc_reserve_string(string: &mut String, additional: usize, exact: bool) -> Result<(), JavaFault> {
                let result = if exact { string.try_reserve_exact(additional) } else { string.try_reserve(additional) };
                result.map_err(|_| match string.len().checked_add(additional) {
                    Some(bytes) if bytes <= isize::MAX as usize => JavaFault::OutOfMemory(bytes as i64),
                    _ => JavaFault::Panic,
                })
            }

            #[repr(C)]
            #[derive(Clone, Copy, Debug, PartialEq, Eq)]
            pub struct RjcResult {
                pub value: i64,
                pub status: i64,
            }

            #[allow(dead_code)]
            impl RjcResult {
                fn ok(value: i64) -> Self {
                    RjcResult { value, status: %d }
                }

                fn fault(fault: JavaFault) -> Self {
                    match fault {
                        JavaFault::DivideByZero => RjcResult { value: 0, status: %d },
                        JavaFault::IndexOutOfBounds(index, length) => RjcResult {
                            value: (i64::from(length as u32) << 32) | i64::from(index as u32),
                            status: %d,
                        },
                        JavaFault::NegativeArraySize(size) => RjcResult { value: i64::from(size), status: %d },
                        JavaFault::OutOfMemory(bytes) => RjcResult { value: bytes, status: %d },
                        JavaFault::Overflow(kind) => RjcResult { value: kind, status: %d },
                        JavaFault::Panic => RjcResult { value: 0, status: %d },
                        JavaFault::StringIndexOutOfBounds(index, length, latin) => RjcResult {
                            value: (i64::from(latin) << 63) | (i64::from(length as u32) << 32) | i64::from(index as u32),
                            status: %d,
                        },
                        // The one status with more in it: the length and the number of arguments (NativeSignature).
                        JavaFault::StringRangeOutOfBounds(begin, end, length, tail) => RjcResult {
                            value: (i64::from(end as u32) << 32) | i64::from(begin as u32),
                            status: (i64::from(length as u32) << 32) | (i64::from(tail) << 8) | %d,
                        },
                    }
                }
            }
            """.formatted(NativeSignature.STATUS_OK, NativeSignature.STATUS_DIVIDE_BY_ZERO,
                    NativeSignature.STATUS_INDEX_OUT_OF_BOUNDS, NativeSignature.STATUS_NEGATIVE_ARRAY_SIZE,
                    NativeSignature.STATUS_OUT_OF_MEMORY, NativeSignature.STATUS_OVERFLOW, NativeSignature.STATUS_PANIC,
                    NativeSignature.STATUS_STRING_INDEX_OUT_OF_BOUNDS, NativeSignature.STATUS_STRING_RANGE_OUT_OF_BOUNDS);

    static String scalarExport(NativeSignature abi, String method, String target, Signature signature) {
        int arity = signature.parameters().size();
        String arguments = IntStream.range(0, arity).mapToObj(i -> "bits" + i + ": i64").collect(Collectors.joining(", "));
        String call = target + "(" + IntStream.range(0, arity)
                .mapToObj(i -> fromBits((Primitive) signature.parameters().get(i), "bits" + i))
                .collect(Collectors.joining(", ")) + ")";
        boolean checked = abi == NativeSignature.CHECKED_SCALAR;
        String result = checked ? "RjcResult" : "i64";
        String body = checked ? """
                    match __rjc_guard(|| %s) {
                        Ok(value) => RjcResult::ok(%s),
                        Err(fault) => RjcResult::fault(fault),
                    }
                """.formatted(call, resultBits(signature, "value")) : "    " + resultBits(signature, call) + "\n";
        return "\n#[no_mangle]\npub extern \"C\" fn " + abi.symbol(method) + "(" + arguments + ") -> "
                + result + " {\n" + body + "}\n";
    }

    /** A Java array as a slice of the Rust type its elements carry: Java's byte[] holds the bits of u8. */
    static final String VIEW = """
            // Safety: an implementation states that both types have one size and alignment and that every
            // bit pattern is a value of both. The slice keeps the lifetime and the exclusivity of its source.
            unsafe trait RjcCarrier<R> {}
            unsafe impl RjcCarrier<u8> for i8 {}
            unsafe impl RjcCarrier<u32> for i32 {}
            unsafe impl RjcCarrier<u64> for i64 {}
            unsafe impl RjcCarrier<usize> for i64 {}
            unsafe impl RjcCarrier<isize> for i64 {}
            #[allow(dead_code)]
            #[inline]
            fn __rjc_view<J: RjcCarrier<R>, R>(values: &[J]) -> &[R] {
                const { assert!(size_of::<J>() == size_of::<R>() && align_of::<J>() == align_of::<R>()) };
                unsafe { core::slice::from_raw_parts(values.as_ptr().cast(), values.len()) }
            }
            #[allow(dead_code)]
            #[inline]
            fn __rjc_view_mut<J: RjcCarrier<R>, R>(values: &mut [J]) -> &mut [R] {
                const { assert!(size_of::<J>() == size_of::<R>() && align_of::<J>() == align_of::<R>()) };
                unsafe { core::slice::from_raw_parts_mut(values.as_mut_ptr().cast(), values.len()) }
            }
            """;

    /** {@code [a, b]} of Rust values given by value: the varargs of a Rust library function. */
    static final String ARRAY_OF = "<array>";
    static final String ARRAY_PLACE = "__rjc_array_place", ARRAY_VALUE = "__rjc_array_value", ARRAY_LENGTH = "__rjc_array_length";

    /**
     * Added once to a library that reads an array of mutable references, the [&mut T; N] of
     * get_disjoint_mut. An index is checked as Java checks it.
     */
    static final String ARRAYS = """

            /** One reference of the array, reborrowed. */
            #[allow(dead_code)]
            #[inline]
            fn __rjc_array_place<'a, T: ?Sized, const N: usize>(values: &'a mut [&mut T; N], index: i32) -> Result<&'a mut T, JavaFault> {
                values.get_mut(index as usize).map(|value| &mut **value).ok_or(JavaFault::IndexOutOfBounds(index, N as i32))
            }
            /** One Option of a reference, reborrowed. */
            #[allow(dead_code)]
            #[inline]
            fn __rjc_array_value<'a, T, const N: usize>(values: &'a mut [Option<&mut T>; N], index: i32) -> Result<Option<&'a mut T>, JavaFault> {
                values.get_mut(index as usize).map(|value| value.as_deref_mut()).ok_or(JavaFault::IndexOutOfBounds(index, N as i32))
            }
            #[allow(dead_code)]
            #[inline]
            fn __rjc_array_check<T, const N: usize>(_: &[T; N], index: i32) -> Result<(), JavaFault> {
                if (index as usize) < N { Ok(()) } else { Err(JavaFault::IndexOutOfBounds(index, N as i32)) }
            }
            #[allow(dead_code)]
            #[inline]
            fn __rjc_array_length<T, const N: usize>(_: &[T; N]) -> i32 { N as i32 }
            """;

    /** Element {@code index} of a local that holds an array of Rust values: the reference, or the Option of one. */
    static Expr arrayElement(Local array, Type element, Expr index) {
        boolean place = element instanceof RustValue value && value.access() == RustValue.Access.REBORROW;
        return new StaticCall(place ? ARRAY_PLACE : ARRAY_VALUE, new Signature(element, List.of(array.type(), Primitive.I32)),
                List.of(new Read(array), index), true);
    }

    static Expr arrayLength(Local array) {
        return new StaticCall(ARRAY_LENGTH, new Signature(Primitive.I32, List.of(array.type())), List.of(new Read(array)));
    }

    /**
     * The wrappers that write to a variable of the calling method, with the value it starts with:
     * the text of fromUtf8Lossy, and the variable that Place.holding makes.
     */
    private static final java.util.Map<String, String> STORES =
            java.util.Map.of("__rjc_rust_string_from_utf8_lossy", "String::new()", "__rjc_place_holding", "None",
                    "__rjc_osstr_tostringlossy", "String::new()", "__rjc_osstr_display", "String::new()",
                    "__rjc_path_tostringlossy", "String::new()", "__rjc_path_display", "String::new()");
    /** Stands for the variable until the function is written, with the value it starts with. */
    private static final java.util.regex.Pattern SLOT = java.util.regex.Pattern.compile("&mut __rjc_slot<([^>]*)>");

    /**
     * Declares a variable for each call that writes to one, at the start of the function: what it
     * holds lives as long as the function's locals, and rustc refuses a use of it after the same
     * call wrote the next one.
     */
    private static String stores(String function) {
        var slots = SLOT.matcher(function);
        if (!slots.find()) return function;
        int body = function.indexOf(" {\n") + 3, count = 0;
        var declared = new StringBuilder();
        var written = new StringBuilder();
        do {
            slots.appendReplacement(written, "&mut store" + count);
            declared.append("    let mut store").append(count++).append(" = ").append(slots.group(1)).append(";\n");
        } while (slots.find());
        slots.appendTail(written);
        return written.substring(0, body) + declared + written.substring(body);
    }

    /**
     * Added once to a library that exports a method with slice parameters, which are the exports
     * that call it. Besides those exports, only it and VIEW are unsafe code in this class.
     */
    static final String CLEAR_UPPER = """

            #[cfg(target_arch = "x86_64")]
            #[target_feature(enable = "avx")]
            #[allow(dead_code)]
            unsafe fn __rjc_vzeroupper() {
                core::arch::x86_64::_mm256_zeroupper()
            }

            /**
             * Clears the upper halves of the vector registers when the processor has them. A
             * JIT-compiled caller can leave them in use, and code built for the baseline
             * processor then runs several times slower (measured, docs/BENCHMARK-RESULTS.md).
             */
            #[allow(dead_code)]
            #[inline]
            fn __rjc_clear_upper() {
                #[cfg(target_arch = "x86_64")]
                if std::is_x86_feature_detected!("avx") {
                    unsafe { __rjc_vzeroupper() }
                }
            }
            """;

    /** Bytes of one element, for the slice types that can be a parameter of a native method. */
    private static final Map<String, Integer> ELEMENT_BYTES = Map.ofEntries(Map.entry("i8", 1), Map.entry("u8", 1),
            Map.entry("i16", 2), Map.entry("u16", 2), Map.entry("i32", 4), Map.entry("u32", 4), Map.entry("f32", 4),
            Map.entry("i64", 8), Map.entry("u64", 8), Map.entry("isize", 8), Map.entry("usize", 8), Map.entry("f64", 8));

    /** A parameter that is a slice of primitives: {@code &[T]}, or {@code &mut [T]} when native code may write it. */
    record SliceParameter(String element, int bytes, boolean mutable, boolean text) {
        SliceParameter(String element, int bytes, boolean mutable) {
            this(element, bytes, mutable, false);
        }

        /**
         * Null when the type is not such a slice. A Java String ({@code &str}) crosses as the
         * read-only slice of its UTF-8 bytes (dev.rjc.runtime.bridge.NativeText).
         */
        static SliceParameter of(Type type) {
            if (!(type instanceof RustValue value)) return null;
            String rust = value.rust();
            if (rust.equals(Text.TYPE.rust())) return new SliceParameter("u8", 1, false, true);
            boolean mutable = rust.startsWith("&mut [");
            if (!mutable && !rust.startsWith("&[") || !rust.endsWith("]")) return null;
            String element = rust.substring(mutable ? 6 : 2, rust.length() - 1);
            Integer bytes = ELEMENT_BYTES.get(element);
            return bytes == null ? null : new SliceParameter(element, bytes, mutable);
        }
    }

    /** The result of a native method that returns a java.lang.String: an owned Rust String. */
    static final RustValue TEXT_RESULT = new RustValue("String", "String::new()", RustValue.Access.OWNED);

    /** The owned String of a returned str, or null when the value is no str. */
    static Expr ownText(Expr value) {
        // A RustString that a lambda yields is an owned String already.
        if (value.type().equals(TEXT_RESULT)) return value;
        if (!value.type().equals(NativeIr.Text.TYPE)) return null;
        return new NativeIr.StaticCall("String::from", new Signature(TEXT_RESULT, List.of(NativeIr.Text.TYPE)), List.of(value));
    }

    static boolean textResult(Signature signature) {
        return signature.result().equals(TEXT_RESULT);
    }

    /** The element of a result that is an array of primitives which Java receives, else null. */
    static Primitive arrayResult(Signature signature) {
        return signature.result() instanceof OwnedArray array && !array.fixed() && array.element() instanceof Primitive element ? element : null;
    }

    /** A result whose value waits in the thread's slot: a String or an array. */
    static boolean handedResult(Signature signature) {
        return textResult(signature) || arrayResult(signature) != null;
    }

    /** The Java type of what a native method returns to Java. */
    static String javaResult(Signature signature) {
        if (textResult(signature)) return "java.lang.String";
        if (arrayResult(signature) != null) return arrayResult(signature).javaType + "[]";
        return signature.result() instanceof Primitive primitive ? primitive.javaType : "void";
    }

    /**
     * The value an export returns for a result: its bits, or for a String the length of its UTF-8,
     * whose bytes wait in the thread's slot until the binding takes them (rjc_text_take).
     */
    private static String resultBits(Signature signature, String value) {
        if (textResult(signature)) return "__rjc_text_put(" + value + ")";
        if (arrayResult(signature) != null) return "__rjc_array_put(" + value + ")";
        return signature.result() instanceof Primitive primitive ? toBits(primitive, value) : "{ let () = " + value + "; 0 }";
    }

    /** The bits of a primitive in a packed record: a boolean takes one, the others their size. */
    static int width(Primitive primitive) {
        return switch (primitive) {
            case BOOL -> 1;
            case I8 -> 8;
            case I16, U16 -> 16;
            case I32, F32 -> 32;
            case I64, F64 -> 64;
        };
    }

    /** The bits of the primitives of a record, nested records included. */
    static int width(ValueRecord record) {
        int bits = 0;
        for (var field : record.fields()) bits += field instanceof ValueRecord nested ? width(nested) : width((Primitive) field);
        return bits;
    }

    /** Whether a record result is returned as one long: its primitives fit into 64 bits. */
    static boolean packed(ValueRecord record) {
        return width(record) <= 64;
    }

    private static void pack(ValueRecord record, String value, List<String> parts, int[] offset) {
        for (int index = 0; index < record.fields().size(); index++) {
            String field = value + ".field" + index;
            if (record.fields().get(index) instanceof ValueRecord nested) {
                pack(nested, field, parts, offset);
                continue;
            }
            var primitive = (Primitive) record.fields().get(index);
            // The bits of the value, zero above its width, then moved to its offset.
            String bits = switch (primitive) {
                case BOOL, U16 -> "(" + field + " as u64)";
                case I8 -> "(" + field + " as u8 as u64)";
                case I16 -> "(" + field + " as u16 as u64)";
                case I32 -> "(" + field + " as u32 as u64)";
                case F32 -> "(" + field + ".to_bits() as u64)";
                case I64 -> "(" + field + " as u64)";
                case F64 -> field + ".to_bits()";
            };
            parts.add(offset[0] == 0 ? bits : "(" + bits + " << " + offset[0] + ")");
            offset[0] += width(primitive);
        }
    }

    /**
     * A function that calls target and returns the record as one i64: each primitive at its offset,
     * in the order of the fields, nested records flattened; the binding takes them apart in the same
     * order. Its signature, which the export uses, has the parameters of target and an i64 result.
     * receiver is the struct of a native object whose method target is, or null.
     */
    static Signature recordPacked(StringBuilder generated, String adapter, String target, Signature signature, boolean fallible,
                                  String receiver) {
        var record = (ValueRecord) signature.result();
        var parameters = new java.util.ArrayList<String>();
        var passed = new java.util.ArrayList<String>();
        if (receiver != null) {
            parameters.add("this: &mut " + receiver);
            passed.add("this");
        }
        for (int index = 0; index < signature.parameters().size(); index++) {
            parameters.add("arg" + index + ": " + type(signature.parameters().get(index)));
            passed.add("arg" + index);
        }
        var parts = new java.util.ArrayList<String>();
        pack(record, "value", parts, new int[1]);
        String bits = parts.isEmpty() ? "0" : "(" + String.join(" | ", parts) + ") as i64";
        generated.append("\n#[allow(clippy::all)]\n#[inline]\nfn ").append(adapter).append("(").append(String.join(", ", parameters)).append(")")
                .append(fallible ? " -> Result<i64, JavaFault>" : " -> i64").append(" {\n    let value = ").append(target)
                .append("(").append(String.join(", ", passed)).append(")").append(fallible ? "?" : "").append(";\n    ")
                .append(fallible ? "Ok(" + bits + ")" : bits).append("\n}\n");
        return new Signature(Primitive.I64, signature.parameters());
    }

    /** The slots that a record result takes: one for each primitive in it, nested records included. */
    static int slots(ValueRecord record) {
        int count = 0;
        for (var field : record.fields()) count += field instanceof ValueRecord nested ? slots(nested) : 1;
        return count;
    }

    private static void writeSlots(ValueRecord record, String value, StringBuilder code, int[] next) {
        for (int index = 0; index < record.fields().size(); index++) {
            String field = value + ".field" + index;
            if (record.fields().get(index) instanceof ValueRecord nested) {
                writeSlots(nested, field, code, next);
            } else {
                code.append("        *slot").append(next[0]++).append(" = ").append(toBits((Primitive) record.fields().get(index), field)).append(";\n");
            }
        }
    }

    /**
     * A function that calls target and writes the record it returns into out, one slot per
     * primitive (dev.rjc.runtime.bridge.NativeResult); its signature, which the export uses, has out as a
     * last parameter, a shared array of longs, and no result. receiver is the struct of a native
     * object whose method target is, or null.
     */
    static Signature recordOut(StringBuilder generated, String adapter, String target, Signature signature, boolean fallible,
                               String receiver) {
        var record = (ValueRecord) signature.result();
        var parameters = new java.util.ArrayList<String>();
        var passed = new java.util.ArrayList<String>();
        if (receiver != null) {
            parameters.add("this: &mut " + receiver);
            passed.add("this");
        }
        for (int index = 0; index < signature.parameters().size(); index++) {
            parameters.add("arg" + index + ": " + type(signature.parameters().get(index)));
            passed.add("arg" + index);
        }
        parameters.add("out: &mut [i64]");
        int count = slots(record);
        var writes = new StringBuilder();
        writeSlots(record, "value", writes, new int[1]);
        generated.append("\n#[allow(clippy::all)]\nfn ").append(adapter).append("(").append(String.join(", ", parameters)).append(")")
                .append(fallible ? " -> Result<(), JavaFault>" : "").append(" {\n    let value = ").append(target)
                .append("(").append(String.join(", ", passed)).append(")").append(fallible ? "?" : "").append(";\n")
                // The binding passes at least this many slots; the pattern names them without a bounds check.
                .append("    if let [").append(IntStream.range(0, count).mapToObj(slot -> "slot" + slot + ", ").collect(Collectors.joining()))
                .append("..] = out {\n").append(writes).append("    }\n")
                .append(fallible ? "    Ok(())\n" : "").append("}\n");
        var outSignature = new java.util.ArrayList<>(signature.parameters());
        outSignature.add(new NativeIr.Slice(Primitive.I64, true, true));
        return new Signature(new RustValue("()", "()"), outSignature);
    }

    /** A parameter that is a dev.rjc.runtime.bridge.SharedArray: its elements, which native code may write. */
    static boolean shared(Type type) {
        return type instanceof NativeIr.Slice slice && slice.mutable();
    }

    /** Whether the binding carries a parameter as several values: a shared array, a view of one or a record. */
    static boolean carriesParts(Signature signature) {
        return signature.parameters().stream().anyMatch(type -> type instanceof NativeIr.Slice || type instanceof ValueRecord);
    }

    /** A shared array or view: the binding passes its address and its length as two primitives. */
    private static String sharedFromBits(int index, NativeIr.Slice elements, List<String> arguments, StringBuilder code) {
        String element = type(elements.element());
        String access = elements.mutable() ? "mut" : "const";
        String borrow = elements.mutable() ? "&mut " : "&";
        arguments.add("bits" + index + ": i64");
        arguments.add("len" + index + ": i64");
        code.append("    let slice").append(index).append(": ").append(borrow).append("[").append(element).append("] = if len").append(index)
                .append(" == 0 { ").append(borrow).append("[] } else { unsafe { core::slice::from_raw_parts")
                .append(elements.mutable() ? "_mut" : "").append("(bits").append(index)
                .append(" as *").append(access).append(" ").append(element).append(", len").append(index).append(" as usize) } };\n");
        return "slice" + index;
    }

    /** A record that arrives as one i64 for each primitive in it. */
    private static String recordFromBits(ValueRecord record, String name, List<String> arguments) {
        var fields = new java.util.ArrayList<String>();
        for (int index = 0; index < record.fields().size(); index++) {
            String field = name + "_" + index;
            if (record.fields().get(index) instanceof ValueRecord nested) {
                fields.add("field" + index + ": " + recordFromBits(nested, field, arguments));
            } else {
                arguments.add(field + ": i64");
                fields.add("field" + index + ": " + fromBits((Primitive) record.fields().get(index), field));
            }
        }
        return record.name() + " { " + String.join(", ", fields) + " }";
    }

    static boolean hasSlices(Signature signature) {
        return signature.parameters().stream().anyMatch(type -> SliceParameter.of(type) != null);
    }

    /**
     * The exported function of a method with slice parameters. A primitive arrives as an i64; a
     * slice arrives as an address and an element count.
     */
    static String sliceExport(NativeSignature abi, String method, String target, Signature signature) {
        return sliceExport(abi, method, target, signature, null);
    }

    /** With object, the struct of a native object, the first parameter is the address of the object the method belongs to. */
    static String sliceExport(NativeSignature abi, String method, String target, Signature signature, String object) {
        var arguments = new java.util.ArrayList<String>();
        var passed = new java.util.ArrayList<String>();
        var slices = new StringBuilder();
        boolean pointerSized = false;
        for (int index = 0; index < signature.parameters().size(); index++) {
            var type = signature.parameters().get(index);
            var slice = SliceParameter.of(type);
            if (object != null && index == 0) {
                // Safety: as for every method of a native object; see objectExport.
                arguments.add("handle: i64");
                slices.append("    let this = unsafe { &mut *(handle as *mut ").append(object).append(") };\n");
                passed.add("this");
                continue;
            }
            if (type instanceof NativeIr.Slice elements) {
                passed.add(sharedFromBits(index, elements, arguments, slices));
                continue;
            }
            if (type instanceof ValueRecord record) {
                passed.add(recordFromBits(record, "bits" + index, arguments));
                continue;
            }
            if (slice == null) {
                arguments.add("bits" + index + ": i64");
                passed.add(fromBits((Primitive) type, "bits" + index));
                continue;
            }
            pointerSized |= slice.element().endsWith("size");
            arguments.add("data" + index + ": *" + (slice.mutable() ? "mut " : "const ") + slice.element());
            arguments.add("len" + index + ": i64");
            // A slice of no elements is made without the address, which then need not be valid.
            String bytes = slice.text() ? "bytes" : "slice";
            slices.append("    let ").append(bytes).append(index).append(": ").append(slice.text() ? "&[u8]" : type(type))
                    .append(" = if len").append(index)
                    .append(" == 0 { &").append(slice.mutable() ? "mut " : "").append("[] } else { unsafe { core::slice::from_raw_parts")
                    .append(slice.mutable() ? "_mut" : "").append("(data").append(index).append(", len").append(index)
                    .append(" as usize) } };\n");
            if (slice.text()) {
                // The binding passes the UTF-8 of a string without unpaired surrogates; the check costs one pass.
                slices.append("    let slice").append(index).append(": &str = core::str::from_utf8(bytes").append(index)
                        .append(").expect(\"RJC passes a Java string as UTF-8\");\n");
            }
            passed.add("slice" + index);
        }
        String call = target + "(" + String.join(", ", passed) + ")";
        boolean unit = !(signature.result() instanceof Primitive) && !handedResult(signature);
        boolean checked = abi == NativeSignature.CHECKED_SCALAR;
        String body = checked ? """
                    match __rjc_guard(|| %s) {
                        Ok(value) => RjcResult::ok(%s),
                        Err(fault) => RjcResult::fault(fault),
                    }
                """.formatted(call, resultBits(signature, "value"))
                : unit ? "    " + call + ";\n    0\n" : "    " + resultBits(signature, call) + "\n";
        return "\n" + (pointerSized ? "const _: () = assert!(core::mem::size_of::<usize>() == 8);\n" : "")
                + """
                // Safety: for every slice the generated binding passes memory that holds len initialized
                // elements and stays valid and in place until the function returns. Nothing else writes
                // it during the call, and nothing else reads a slice that this function may write.
                #[no_mangle]
                """ + "pub unsafe extern \"C\" fn " + abi.symbol(method) + "(" + String.join(", ", arguments) + ") -> "
                + (checked ? "RjcResult" : "i64") + " {\n" + (clearUpper(signature) ? "    __rjc_clear_upper();\n" : "") + slices + body + "}\n";
    }

    /**
     * Whether an export clears the upper halves of the vector registers first: not when its only
     * array is the slots of a record result, which a few stores fill. Such an export may then be a
     * critical call (the feature check is an atomic load).
     */
    private static boolean clearUpper(Signature signature) {
        var parameters = signature.parameters();
        return parameters.isEmpty() || !(parameters.getLast() instanceof NativeIr.Slice out && out.element() == Primitive.I64 && out.mutable()
                && parameters.subList(0, parameters.size() - 1).stream().allMatch(Primitive.class::isInstance)
                && signature.result() instanceof RustValue unit && unit.rust().equals("()"));
    }

    /**
     * The exported function of a constructor or a method of a native object. A constructor
     * (initial is the struct with its fields at their first values) returns the address of the new
     * object; a method receives that address first. Its parameters are the Rust types: a shared array
     * or a record arrives in parts, another native object as its address (its struct in structs).
     */
    static String objectExport(NativeSignature abi, String method, String target, Signature signature, boolean fallible,
                               String initial, String struct, List<String> structs) {
        boolean constructor = initial != null;
        var arguments = new java.util.ArrayList<String>();
        var passed = new java.util.ArrayList<String>();
        var objects = new StringBuilder();
        if (!constructor) arguments.add("handle: i64");
        passed.add(constructor ? "&mut object" : "this");
        for (int index = 0; index < signature.parameters().size(); index++) {
            var type = signature.parameters().get(index);
            if (type instanceof NativeIr.Slice elements) {
                // Safety: as for a shared array of a static method; see sliceExport.
                passed.add(sharedFromBits(index, elements, arguments, objects));
                continue;
            }
            if (type instanceof ValueRecord record) {
                passed.add(recordFromBits(record, "bits" + index, arguments));
                continue;
            }
            arguments.add("bits" + index + ": i64");
            if (structs.get(index) != null) {
                // Safety: as for the receiver; the binding has checked that no two handles of the call are one object.
                objects.append("    let object").append(index).append(" = unsafe { &mut *(bits").append(index).append(" as *mut ")
                        .append(structs.get(index)).append(") };\n");
                passed.add("object" + index);
            } else {
                passed.add(fromBits((Primitive) signature.parameters().get(index), "bits" + index));
            }
        }
        String call = target + "(" + String.join(", ", passed) + ")";
        String value = signature.result() instanceof Primitive primitive ? toBits(primitive, "value") : "{ let () = value; 0 }";
        boolean checked = abi == NativeSignature.CHECKED_SCALAR;
        var code = new StringBuilder("\n");
        if (constructor) {
            code.append("#[no_mangle]\npub extern \"C\" fn ");
        } else {
            code.append("""
                    // Safety: the handle is the address a constructor returned and close has not received.
                    // The binding lets one thread use it, and native code does not call back, so nothing
                    // else refers to the object during the call.
                    #[no_mangle]
                    """).append("pub unsafe extern \"C\" fn ");
        }
        code.append(abi.symbol(method)).append("(").append(String.join(", ", arguments)).append(") -> ")
                .append(checked ? "RjcResult" : "i64").append(" {\n");
        if (constructor) {
            code.append("    let mut object = ").append(initial).append(";\n")
                    .append(fallible ? "    if let Err(fault) = __rjc_guard(|| " + call + ") {\n        return RjcResult::fault(fault);\n    }\n"
                            : "    " + call + ";\n")
                    .append("    RjcResult::ok(Box::into_raw(Box::new(object)) as i64)\n");
        } else {
            code.append("    let this = unsafe { &mut *(handle as *mut ").append(struct).append(") };\n").append(objects);
            if (fallible) {
                code.append("    match __rjc_guard(|| ").append(call).append(") {\n        Ok(value) => RjcResult::ok(").append(value)
                        .append("),\n        Err(fault) => RjcResult::fault(fault),\n    }\n");
            } else {
                code.append("    let value = ").append(call).append(";\n    ").append(value).append("\n");
            }
        }
        return code.append("}\n").toString();
    }

    private static String fromBits(Primitive type, String bits) {
        return switch (type) {
            case BOOL -> bits + " != 0";
            case F32 -> "f32::from_bits(" + bits + " as u32)";
            case F64 -> "f64::from_bits(" + bits + " as u64)";
            case I64 -> bits;
            default -> bits + " as " + type.rustType;
        };
    }

    private static String toBits(Primitive type, String value) {
        return switch (type) {
            case F32, F64 -> value + ".to_bits() as i64";
            case I64 -> value;
            default -> value + " as i64";
        };
    }

    static String type(Type type) {
        return switch (type) {
            case Primitive primitive -> primitive.rustType;
            case ValueRecord record -> record.name();
            case Slice slice -> (slice.mutable() ? "&mut [" : "&[") + type(slice.element()) + "]";
            case OwnedArray array -> array.fixed() ? "[" + type(array.element()) + "; _]" : "Vec<" + type(array.element()) + ">";
            case NativeIr.Bundle bundle -> throw new InvalidIr("the components of " + bundle.name() + " are parameters of their own");
            case RustValue value -> value.rust();
        };
    }

    static String expression(Expr expression) {
        return expression(expression, null);
    }

    private static String expression(Expr expression, Set<String> checkedCalls) {
        return switch (expression) {
            case Constant constant -> literal(constant);
            case Text text -> text(text.value());
            case Read read -> place(read.place(), checkedCalls);
            case ArrayLength length -> "(" + length.array().name() + ".len() as i32)";
            case ArrayValue array -> array.values().isEmpty() ? "[" + zero(array.element()) + "; " + array.length() + "]"
                    : array.values().stream().map(value -> expression(value, checkedCalls)).collect(Collectors.joining(", ", "[", "]"));
            case Borrow borrow when borrow.viewed() != null -> (borrow.mutable() ? "__rjc_view_mut::<" : "__rjc_view::<")
                    + type(borrow.element()) + ", " + borrow.viewed() + ">("
                    + (borrow.mutable() ? "&mut " : borrow.array().type() instanceof Slice ? "" : "&")
                    + expression(borrow.array(), checkedCalls) + ")";
            case Borrow borrow when borrow.array().type() instanceof Slice -> expression(borrow.array(), checkedCalls);
            case Borrow borrow when borrow.array().type() instanceof OwnedArray array && array.fixed() ->
                    "(&" + (borrow.mutable() ? "mut " : "") + expression(borrow.array(), checkedCalls) + " as "
                            + type(borrow.type()) + ")";
            case Borrow borrow -> "&" + expression(borrow.array(), checkedCalls);
            case Closure closure -> closure(closure, checkedCalls);
            case Binary binary -> binary(binary, checkedCalls);
            case Unary unary -> unary(unary, checkedCalls);
            case Convert cast -> cast(cast, checkedCalls);
            case Select select -> "(if " + expression(select.condition(), checkedCalls) + " { "
                    + expression(select.onTrue(), checkedCalls) + " } else { "
                    + expression(select.onFalse(), checkedCalls) + " })";
            case StaticCall call -> call(call, checkedCalls);
            case Construct record -> record.type().name() + " { " + IntStream.range(0, record.arguments().size())
                    .mapToObj(index -> "field" + index + ": " + expression(record.arguments().get(index), checkedCalls))
                    .collect(Collectors.joining(", ")) + " }";
        };
    }

    /**
     * A closure. A body that may fail is written as a function that yields a Result, so that
     * `?` works inside it, and __rjc_raise turns a fault into unwinding.
     */
    private static String closure(Closure closure, Set<String> checkedCalls) {
        String result = type(closure.result());
        String head = "|" + closure.parameters().stream()
                .map(local -> (local.type() instanceof RustValue value && value.owned() ? "mut " : "") + local.name() + ": " + type(local.type()))
                .collect(Collectors.joining(", ")) + "| -> " + result + " { ";
        if (closure.block() != null) {
            // The statements of a method body, as the function that yields a Result. `return`
            // leaves this function only, as Java's return leaves the lambda.
            String function = flow("|| -> Result<" + result + ", JavaFault>", closure.block(), closure.parameters(),
                    checkedCalls == null ? Set.of() : checkedCalls, true).stripTrailing();
            return head + "__rjc_raise((" + escaping(closure, function) + ")()) }";
        }
        String body = expression(closure.body(), checkedCalls == null ? Set.of() : checkedCalls);
        // The body leaves early when an operation of its own may fail (a checked division or read,
        // a fallible Rust function), or when it calls a method of the program that may: that call
        // is written with `?`, which nothing else in an expression is.
        if (ScalarRegion.mayFail(closure.body()) || body.contains("?")) body = "__rjc_raise((|| -> Result<" + result + ", JavaFault> { Ok(" + body + ") })())";
        return head + escaping(closure, body) + " }";
    }

    /** The start of a closure that takes parameters: closure() names each one lambda, its depth and its position. */
    private static final Pattern CLOSURE = Pattern.compile("(?<!move )\\|(?=(?:mut )?lambda\\d+_\\d+: )");

    /**
     * The body of a closure that yields an iterator. A closure inside it may be part of that
     * iterator (the map of a flatMap's inner iterator) and outlive the body, so it takes the
     * variables it reads by value, as Java's lambda does. rustc refuses it when one of them is
     * owned by the method.
     */
    private static String escaping(Closure closure, String body) {
        return closure.result() instanceof RustValue value && value.owned() ? CLOSURE.matcher(body).replaceAll("move |") : body;
    }

    /** An argument that borrows a value for the call: an owned value, or a mutable reference that is reborrowed. */
    private static boolean borrowsOwned(Expr expression) {
        return expression instanceof Read read && (read.place().base().type() instanceof RustValue value
                && value.access() != RustValue.Access.COPY || read.place().projections().isEmpty() && shared(read.type()));
    }

    /** The native object of a method (`this`) or one of its fields (`this.f0`): not a parameter of its own. */
    static boolean member(Local local) {
        return local.name().equals("this") || local.name().startsWith("this.");
    }

    /**
     * A call. When an argument borrows an owned value, the other arguments are evaluated first, in
     * order, so that an argument which uses the same value does not overlap the borrow. Java
     * evaluates the receiver reference first, which has no effect, and then the arguments in order.
     */
    private static String call(StaticCall call, Set<String> checkedCalls) {
        String suffix = call.fallible() || checkedCalls != null && checkedCalls.contains(call.target()) ? "?" : "";
        var arguments = call.arguments();
        String store = STORES.containsKey(call.target()) ? ", &mut __rjc_slot<" + STORES.get(call.target()) + ">" : "";
        if (call.target().equals(ARRAY_OF)) {
            return arguments.stream().map(value -> argument(true, value, checkedCalls)).collect(Collectors.joining(", ", "[", "]"));
        }
        // array[i].set(array[j].get()): the reference is taken after the other arguments, which may
        // borrow the same array; the index is checked first, as Java checks it.
        if (changesWhatIsRead(call, checkedCalls)) {
            // writer.set(writer.get() + 1): the values first, then the &mut of the receiver, which is only a local.
            var values = new StringBuilder("{ ");
            var given = new java.util.ArrayList<String>(List.of(lentArgument(call, 0, checkedCalls)));
            for (int index = 1; index < arguments.size(); index++) {
                String value = reader(call.target(), index, arguments.get(index)) + lentArgument(call, index, checkedCalls);
                if (!(arguments.get(index) instanceof Closure)) {
                    values.append("let argument").append(index).append(" = ").append(value).append("; ");
                    value = "argument" + index;
                }
                given.add(value);
            }
            return values.append(call.target()).append("(").append(String.join(", ", given)).append(store).append(")").append(suffix).append(" }").toString();
        }
        var element = arguments.size() > 1 && call.moves() == StaticCall.Moves.NONE ? heldElement(arguments.getFirst()) : null;
        if (element == null && (call.moves() != StaticCall.Moves.NONE || arguments.stream().noneMatch(RustRegionSource::borrowsOwned))) {
            return call.target() + "(" + IntStream.range(0, arguments.size())
                    .mapToObj(index -> reader(call.target(), index, arguments.get(index)) + lentArgument(call, index, checkedCalls))
                    .collect(Collectors.joining(", ")) + store + ")" + suffix;
        }
        var block = new StringBuilder("{ ");
        var passed = new java.util.ArrayList<String>();
        for (int index = 0; index < arguments.size(); index++) {
            if (index == 0 && element != null) {
                block.append("__rjc_array_check(&").append(((Read) element.arguments().get(0)).place().base().name()).append(", ")
                        .append(expression(element.arguments().get(1), checkedCalls)).append(")?; ");
                passed.add(expression(element, checkedCalls));
            } else if (borrowsOwned(arguments.get(index))) {
                passed.add(lentArgument(call, index, checkedCalls));
            } else if (arguments.get(index).type() instanceof RustValue value && value.owned()
                    && !(arguments.get(index) instanceof StaticCall lent && (RustIntrinsic.lends(lent.target()) || lent.target().equals(PLACE_GET)))) {
                block.append("let mut argument").append(index).append(" = ").append(expression(arguments.get(index), checkedCalls)).append("; ");
                passed.add("&mut argument" + index);
            } else if (arguments.get(index) instanceof Borrow borrow && !(borrow.array() instanceof Read)) {
                // A fresh array gets a name, so that it outlives its slice.
                var array = new Local("array" + index, borrow.array().type());
                block.append("let mut ").append(array.name()).append(" = ").append(expression(borrow.array(), checkedCalls)).append("; ");
                passed.add(expression(new Borrow(new Read(array), borrow.type()), checkedCalls));
            } else {
                block.append("let argument").append(index).append(" = ").append(arguments.get(index).type() instanceof RustValue value && value.owned()
                        ? lentArgument(call, index, checkedCalls) : expression(arguments.get(index), checkedCalls)).append("; ");
                passed.add("argument" + index);
            }
        }
        return block.append(call.target()).append("(").append(String.join(", ", passed)).append(store).append(")").append(suffix).append(" }").toString();
    }

    /**
     * An argument as the function takes it. A function that only reads an owned value takes it
     * shared, so that other readers may hold it too.
     */
    private static String lentArgument(StaticCall call, int index, Set<String> checkedCalls) {
        var value = call.arguments().get(index);
        boolean reads = RustIntrinsic.shares(call.target(), index)
                || call.signature().parameters().get(index) instanceof RustValue reference && reference.sharedOf(value.type());
        // place.get() of a value that Rust does not copy: the function gets the place's own reference.
        if (!call.moves().moves(index) && value instanceof StaticCall got && got.target().equals(PLACE_GET) && got.type() instanceof RustValue held && held.owned()) {
            return (reads ? "&*" : "") + expression(got.arguments().getFirst(), checkedCalls);
        }
        String text = argument(call.moves().moves(index), value, checkedCalls);
        // A function that reads a value of any type (Layout.forValue) takes a number by reference too.
        if (RustIntrinsic.shares(call.target(), index) && (value.type() instanceof Primitive
                || value.type() instanceof RustValue copied && copied.access() == RustValue.Access.COPY && !copied.rust().startsWith("&"))) return "&(" + text + ")";
        return borrowsOwned(value) && text.startsWith("&mut ") && reads ? "&" + text.substring(5) : text;
    }

    private static final String PLACE_GET = "__rjc_place_get";

    /** Whether a call changes its receiver, a local, and an argument reads the same local. */
    private static boolean changesWhatIsRead(StaticCall call, Set<String> checkedCalls) {
        if (call.arguments().size() < 2 || call.moves().moves(0) || RustIntrinsic.shares(call.target(), 0)) return false;
        var first = call.arguments().getFirst();
        boolean placed = first instanceof StaticCall got && got.target().equals(PLACE_GET);
        if (!placed && call.moves() != StaticCall.Moves.REST) return false;         // the block below evaluates the arguments first too
        if (!((placed ? ((StaticCall) first).arguments().getFirst() : first) instanceof Read read) || !borrowsOwned(read)) return false;
        var receiver = java.util.regex.Pattern.compile("\\b" + read.place().base().name() + "\\b");
        return IntStream.range(1, call.arguments().size()).anyMatch(index -> !(call.arguments().get(index) instanceof Closure)
                && receiver.matcher(lentArgument(call, index, checkedCalls)).find());
    }

    /**
     * What goes before a mutable reference that another call made, when the function only reads
     * through it: written out, because rustc does not infer it for a generic {@code &T}.
     */
    private static String reader(String target, int index, Expr argument) {
        return argument instanceof StaticCall && argument.type() instanceof RustValue value && value.access() == RustValue.Access.REBORROW
                && RustIntrinsic.shares(target, index) ? "&*" : "";
    }

    /** The element of an array of references that an argument is, when its index is a constant or a local; else null. */
    private static StaticCall heldElement(Expr argument) {
        return argument instanceof StaticCall call && call.target().equals(ARRAY_PLACE)
                && (call.arguments().get(1) instanceof Constant
                    || call.arguments().get(1) instanceof Read read && read.place().projections().isEmpty()) ? call : null;
    }

    /**
     * One argument of a call. An owned Rust value is borrowed as {@code &mut}, also when it is the
     * result of another call; a call that moves its arguments takes it by value, and a local is
     * then named without a borrow, so that rustc sees the move.
     */
    private static String argument(boolean moved, Expr argument, Set<String> checkedCalls) {
        if (!(argument.type() instanceof RustValue value) || !value.owned()) return expression(argument, checkedCalls);
        if (argument instanceof StaticCall lent && RustIntrinsic.lends(lent.target())) return expression(argument, checkedCalls);
        if (argument instanceof Read read && component(read.place())) return (moved ? "" : "&mut ") + componentName(read.place());
        if (argument instanceof Read read) return moved ? read.place().base().name() : expression(argument, checkedCalls);
        boolean chained = argument instanceof StaticCall builder && RustIntrinsic.chained(builder.target());
        return moved ? expression(argument, checkedCalls) : (chained ? "&mut *" : "&mut ") + expression(argument, checkedCalls);
    }

    /** Whether a place is a component of a tuple local that is not Copy. */
    private static boolean component(Place place) {
        return !place.projections().isEmpty() && place.projections().getFirst() instanceof Component;
    }

    private static String componentName(Place place) {
        var name = new StringBuilder(place.base().name());
        for (var step : place.projections()) name.append('.').append(((Component) step).index());
        return name.toString();
    }

    private static String place(Place place, Set<String> checkedCalls) {
        // A mutable reference in a tuple is reborrowed, as one in a local is. Any other component is
        // read by value: a Copy one is copied, and rustc refuses a second read of one that moved.
        if (component(place)) {
            return (place.type() instanceof RustValue held && held.access() == RustValue.Access.REBORROW ? held.rust().startsWith("&mut ") ? "&mut *" : "&*" : "") + componentName(place);
        }
        if (place.base().type() instanceof RustValue value && value.access() != RustValue.Access.COPY) {
            return (value.owned() ? "&mut " : value.rust().startsWith("&") && !value.rust().startsWith("&mut ") && !value.rust().startsWith(RustValue.BY_REF)
                    ? "&*" : "&mut *") + place.base().name();
        }
        var rust = new StringBuilder(place.base().name());
        int fieldStart = 0;
        if (place.indexedRead()) {
            if (checkedCalls == null) throw new InvalidIr("indexed reads require a checked region");
            String array = place.base().name();
            rust.setLength(0);
            rust.append("(*{ let position: i32 = ").append(index(place, checkedCalls)).append("; ").append(array)
                    .append(".get(position as usize).ok_or(JavaFault::IndexOutOfBounds(position, ").append(array)
                    .append(".len() as i32))? })");
            fieldStart = 1;
        }
        for (var step : place.projections().subList(fieldStart, place.projections().size())) {
            var field = (Field) step;
            rust.append(".field").append(field.index());
        }
        return rust.toString();
    }

    private static String index(Place place, Set<String> checkedCalls) {
        var step = (Index) place.projections().getFirst();
        return expression(step.index(), checkedCalls);
    }
    /** A Rust string literal of the Unicode scalar values of a Java string: printable ASCII as is, the rest escaped. */
    static String text(String value) {
        var text = new StringBuilder("\"");
        value.codePoints().forEach(point -> {
            if (point == '"' || point == '\\') text.append('\\').append((char) point);
            else if (point >= 0x20 && point < 0x7f) text.append((char) point);
            else text.append("\\u{").append(Integer.toHexString(point)).append('}');
        });
        return text.append('"').toString();
    }

    private static String literal(Constant constant) {
        return switch (constant.type()) {
            case BOOL -> constant.value().toString();
            case F32 -> "f32::from_bits(0x" + Integer.toHexString(Float.floatToRawIntBits((Float) constant.value())) + ")";
            case F64 -> "f64::from_bits(0x" + Long.toHexString(Double.doubleToRawLongBits((Double) constant.value())) + ")";
            case U16 -> (int) (Character) constant.value() + "_u16";
            default -> {
                var spelling = constant.value() + "_" + constant.type().rustType;
                yield ((Number) constant.value()).longValue() < 0 ? "(" + spelling + ")" : spelling;
            }
        };
    }

    private static String binary(Binary binary, Set<String> checkedCalls) {
        String left = expression(binary.left(), checkedCalls);
        String right = expression(binary.right(), checkedCalls);
        // A left operand with ? is evaluated into a local first, as Java evaluates it first. In edition 2021 a temporary of ?
        // lives to the end of the statement, and one that holds a borrow with a Drop (a PeekMut of a heap) would conflict
        // with a use of the same collection in the right operand (E0502); the let ends it.
        if (checkedCalls != null && ScalarRegion.mayFail(binary.left()) && ScalarRegion.mayFail(binary.right())) {
            return "{ let left = " + left + "; " + binary(new Binary(binary.operator(), new Read(new Local("left", binary.left().type())), binary.right()), checkedCalls) + " }";
        }
        var operator = binary.operator();
        if (operator.family == PrimitiveOperator.Family.SHIFT) {
            if (operator == PrimitiveOperator.UNSIGNED_RIGHT_SHIFT) {
                var type = binary.type();
                return "((" + left + " as " + (type == Primitive.I32 ? "u32" : "u64")
                        + ").wrapping_shr(" + right + " as u32) as " + type.rustType + ")";
            }
            return left + "." + operator.wrappingMethod + "(" + right + " as u32)";
        }
        if (!operator.wrappingMethod.isEmpty() && PrimitiveSemantics.integer(PrimitiveSemantics.primitive(binary.left()))) {
            if (binary.checksZero()) {
                if (checkedCalls == null) {
                    throw new InvalidIr("exceptional integer arithmetic requires a scalar region");
                }
                return "({ let lhs = " + left + "; let rhs = " + right
                        + "; if rhs == 0 { return Err(JavaFault::DivideByZero); } lhs." + operator.wrappingMethod + "(rhs) })";
            }
            return left + "." + operator.wrappingMethod + "(" + right + ")";
        }
        return "(" + left + " " + operator.rustToken + " " + right + ")";
    }

    private static String unary(Unary unary, Set<String> checkedCalls) {
        String value = expression(unary.operand(), checkedCalls);
        if (unary.operator() == PrimitiveOperator.POSITIVE) return value;
        if (unary.operator() == PrimitiveOperator.NEGATE && PrimitiveSemantics.integer(unary.type())) {
            return value + ".wrapping_neg()";
        }
        return "(" + unary.operator().rustToken + value + ")";
    }

    private static String cast(Convert cast, Set<String> checkedCalls) {
        String value = expression(cast.operand(), checkedCalls);
        var source = PrimitiveSemantics.primitive(cast.operand());
        if (cast.type() == source) return value;
        if (source.family == Primitive.Family.FLOAT && cast.type().promotionRank == 0) value += " as i32";
        return "(" + value + " as " + cast.type().rustType + ")";
    }

    static String scalar(String declaration, ScalarRegion region, Set<String> checkedCalls, boolean checked) {
        var code = new StringBuilder(declaration).append(" {\n");
        for (var local : region.locals()) {
            code.append(local.local().type() instanceof RustValue value && value.owned() || fixedArray(local.local().type()) ? "    let mut " : "    let ")
                    .append(local.local().name()).append(": ").append(type(local.local().type()))
                    .append(" = ").append(expression(local.value(), checkedCalls)).append(";\n");
        }
        String result = expression(region.result(), checkedCalls);
        return stores(code.append("    ").append(checked ? "Ok(" + result + ")" : result).append("\n}\n").toString());
    }

    static String flow(String declaration, ScalarFlow.Graph graph, Set<String> checkedCalls, boolean checked) {
        return flow(declaration, graph, graph.parameters(), checkedCalls, checked);
    }

    /**
     * A function from its statements. {@code own} are the parameters it may change for itself. For a
     * lambda that leaves out the method's locals it reads: an array of the method that a lambda writes
     * is the same array, and a copy would lose what it wrote.
     */
    private static String flow(String declaration, ScalarFlow.Graph graph, List<Local> own, Set<String> checkedCalls, boolean checked) {
        var assigned = graph.assigned();
        var code = new StringBuilder(declaration).append(" {\n");
        for (var parameter : own) {
            // A field of a native object is a place behind `this`, not a value the function owns.
            // Writing an element of a shared array goes through its reference, which stays the same.
            if (assigned.contains(parameter) && !member(parameter) && !shared(parameter.type())) {
                code.append("    let mut ").append(parameter.name()).append(" = ").append(parameter.name()).append(";\n");
            }
        }
        declare(code, graph.locals(), assigned, "    ");
        statements(code, graph.body(), "    ", graph.breakTargets(), checkedCalls, checked, assigned);
        return stores(code.append("}\n").toString());
    }

    /** A [T; N]: its length comes from the value it is assigned, so its local starts without one. */
    private static boolean fixedArray(Type type) {
        return type instanceof OwnedArray array && array.fixed();
    }

    /**
     * The element or key of a collection's iterator in a local's type. Java names only its carrier,
     * Byte for an i8 and a u8, so it is left to rustc, which takes it from the value assigned.
     */
    private static final Pattern ELEMENT = Pattern.compile("(std::(?:vec|collections::[a-z_]+)::[A-Z]\\w*<(?:'_, )?)(?:i8|i16|i32|i64)\\b");

    private static void declare(StringBuilder code, List<Local> locals, Set<Local> assigned, String indent) {
        for (var local : locals) {
            code.append(indent).append(assigned.contains(local) || local.type() instanceof RustValue value && value.owned() || local.type() instanceof OwnedArray
                            ? "let mut " : "let ").append(local.name())
                    .append(": ").append(ELEMENT.matcher(type(local.type())).replaceAll("$1_"));
            // A type with a part rustc infers has no value to start with: rustc checks it is assigned before use.
            // An array starts without a value as well: javac and rustc both check that it is assigned before use.
            if (!(local.type() instanceof RustValue value && value.inferred()) && !(local.type() instanceof OwnedArray)) code.append(" = ").append(initial(local.type()));
            code.append(";\n");
        }
    }

    /** Java loops and exits keep their shape so that rustc and LLVM see ordinary structured loops. */
    private static void statements(StringBuilder code, List<ScalarFlow.Statement> statements, String indent,
                                   Set<Integer> targets, Set<String> checkedCalls, boolean checked, Set<Local> assigned) {
        String inner = indent + "    ";
        for (var statement : statements) {
            switch (statement) {
                case ScalarFlow.Store store -> code.append(indent).append(store.destination().name())
                        .append(" = ").append(expression(store.value(), checkedCalls)).append(";\n");
                case ScalarFlow.WriteElement write -> {
                    code.append(indent).append("{\n");
                    writeElement(code, write, inner, checkedCalls);
                    code.append(indent).append("}\n");
                }
                case ScalarFlow.If branch -> {
                    boolean negate = branch.onTrue().isEmpty();
                    String condition = expression(branch.condition(), checkedCalls);
                    code.append(indent).append("if ").append(negate ? "!(" + condition + ")" : condition).append(" {\n");
                    statements(code, negate ? branch.onFalse() : branch.onTrue(), inner, targets, checkedCalls, checked, assigned);
                    if (!negate && !branch.onFalse().isEmpty()) {
                        code.append(indent).append("} else {\n");
                        statements(code, branch.onFalse(), inner, targets, checkedCalls, checked, assigned);
                    }
                    code.append(indent).append("}\n");
                }
                case ScalarFlow.Loop loop -> {
                    code.append(indent).append(label(loop.label(), targets)).append("loop {\n");
                    statements(code, loop.body(), inner, targets, checkedCalls, checked, assigned);
                    code.append(indent).append("}\n");
                }
                case ScalarFlow.Scope scope when scope.locals().size() == 1 && scope.body().size() == 1 && scope.body().getFirst() instanceof ScalarFlow.Store store
                        && store.destination().equals(scope.locals().getFirst()) && store.value() instanceof StaticCall call && RustIntrinsic.chained(call.target()) ->
                        // The result is the receiver's own &mut, which no local of the Java type can hold.
                        code.append(indent).append(expression(call, checkedCalls)).append(";\n");
                case ScalarFlow.Scope scope -> {
                    code.append(indent).append(label(scope.label(), targets)).append("{\n");
                    declare(code, scope.locals(), assigned, inner);
                    statements(code, scope.body(), inner, targets, checkedCalls, checked, assigned);
                    code.append(indent).append("}\n");
                }
                case ScalarFlow.Break exit -> code.append(indent).append("break 'l").append(exit.label()).append(";\n");
                case ScalarFlow.Return ret -> {
                    var result = expression(ret.value(), checkedCalls);
                    code.append(indent).append("return ").append(checked ? "Ok(" + result + ")" : result).append(";\n");
                }
            }
        }
    }

    private static String label(int label, Set<Integer> targets) {
        return targets.contains(label) ? "'l" + label + ": " : "";
    }

    private static void writeElement(StringBuilder code, ScalarFlow.WriteElement write, String indent, Set<String> checkedCalls) {
        var array = write.target().base().name();
        // Java checks the index before a compound right operand and after a simple one.
        String fault = ".ok_or(JavaFault::IndexOutOfBounds(position, length))?";
        code.append(indent).append("let position: i32 = ").append(index(write.target(), checkedCalls)).append(";\n")
                .append(indent).append("let length = ").append(array).append(".len() as i32;\n");
        if (write.previous() != null) {
            code.append(indent).append("let ").append(write.previous().name()).append(" = *").append(array)
                    .append(".get(position as usize)").append(fault).append(";\n");
        }
        code.append(indent).append("let value = ").append(expression(write.value(), checkedCalls)).append(";\n")
                .append(indent).append("*").append(array).append(".get_mut(position as usize)").append(fault)
                .append(" = value;\n");
    }

    static String record(ValueRecord record) {
        var fields = new StringBuilder("\n#[repr(C)]\n#[derive(Clone, Copy)]\nstruct ").append(record.name()).append(" {\n");
        for (int index = 0; index < record.fields().size(); index++) {
            fields.append("    field").append(index).append(": ").append(type(record.fields().get(index))).append(",\n");
        }
        // rustc confirms the layout that the JVM side of a shared array uses.
        return fields.append("}\nconst _: () = assert!(core::mem::size_of::<").append(record.name())
                .append(">() == ").append(record.bytes()).append(IntStream.range(0, record.fields().size())
                        .mapToObj(index -> " && core::mem::offset_of!(" + record.name() + ", field" + index + ") == "
                                + NativeIr.offset(record, index)).collect(Collectors.joining())).append(");\n").toString();
    }

    private static boolean hashes(ValueRecord record) {
        return record.fields().stream().allMatch(field -> field instanceof ValueRecord nested ? hashes(nested) : field != Primitive.F32 && field != Primitive.F64);
    }

    /** {@code impl Debug} (and Hash) of a record's struct, with the names of the Java record and its components. */
    static String recordDebug(ValueRecord record, String name, List<String> components) {
        var debug = new StringBuilder("impl std::fmt::Debug for ").append(record.name())
                .append(" {\n    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {\n        f.debug_struct(\"").append(name).append("\")");
        for (int index = 0; index < components.size(); index++) {
            debug.append(".field(\"").append(components.get(index)).append("\", &self.field").append(index).append(")");
        }
        debug.append(".finish()\n    }\n}\n");
        // Hash too, the fields in order; Rust hashes no float, so a record with one has none.
        if (record.fields().stream().noneMatch(field -> field == Primitive.F32 || field == Primitive.F64
                || field instanceof ValueRecord nested && !hashes(nested))) {
            debug.append("impl core::hash::Hash for ").append(record.name()).append(" {\n    fn hash<H: core::hash::Hasher>(&self, state: &mut H) {\n");
            for (int index = 0; index < components.size(); index++) debug.append("        self.field").append(index).append(".hash(state);\n");
            debug.append("    }\n}\n");
        }
        return debug.toString();
    }

    static String reduce(String name, boolean packaged, Reduction loop) {
        String binding = (loop.item().type() instanceof Primitive ? "&" : "") + loop.item().name();
        return (packaged ? "fn " : "#[inline(never)]\npub fn ") + name + "(" + loop.input().name() + ": "
                + type(loop.input().type()) + ") -> i32 {\n"
                + "    let mut sum = 0_i32;\n"
                + "    for " + binding + " in " + loop.input().name() + " {\n"
                + "        sum = sum.wrapping_add(" + expression(loop.contribution()) + ");\n"
                + "    }\n    sum\n}\n";
    }

    static String ownedArray(String declaration, OwnedRegion region, Set<String> checkedCalls, boolean checked) {
        String length = region.length().name();
        String array = region.array().name();
        var component = ((OwnedArray) region.array().type()).element();
        if (checked) {
            var initialization = switch (region.initialization()) {
                case Zeroed ignored -> array + ".resize(count, " + zero((Primitive) component) + ");";
                case FullFill fill -> "for " + fill.index().name() + " in 0.." + length + " { "
                        + array + ".push(" + expression(fill.value(), checkedCalls) + "); }";
            };
            // The closure owns the allocation even when a checked fill or consumer exits early.
            var evaluate = "let evaluate = move || -> Result<i32, JavaFault> {\n"
                    + "        let mut " + array + " = " + array + ";\n"
                    + "        " + initialization + "\n"
                    + "        Ok(" + expression(region.result(), checkedCalls) + ")\n    };";
            return ownedExport(declaration, length, array, component, evaluate,
                    "__rjc_guard(evaluate).map_or_else(RjcResult::fault, |value| RjcResult::ok(i64::from(value)))");
        }
        String initialization = switch (region.initialization()) {
            case Zeroed ignored -> array + ".resize(count, "
                    + zero((Primitive) component) + ");";
            case FullFill fill -> array + ".extend((0.." + length + ").map(|" + fill.index().name() + "| "
                    + expression(fill.value()) + "));";
        };
        return ownedExport(declaration, length, array, component, initialization, "RjcResult::ok(i64::from(" + expression(region.result()) + "))");
    }

    static String ownedFlow(String declaration, String function, ScalarFlow.Graph graph, Set<String> checkedCalls, boolean checked) {
        var length = graph.parameters().getFirst();
        var array = graph.parameters().get(1);
        var component = ((OwnedArray) array.type()).element();
        var helper = "fn " + function + "(" + length.name() + ": i32, " + array.name() + ": " + type(array.type())
                + ") -> " + (checked ? "Result<i32, JavaFault>" : "i32");
        String invoke = function + "(" + length.name() + ", " + array.name() + ")";
        String result = checked ? "__rjc_guard(|| " + invoke + ").map_or_else(RjcResult::fault, |value| RjcResult::ok(i64::from(value)))"
                : "RjcResult::ok(i64::from(" + invoke + "))";
        return flow(helper, graph, checkedCalls, checked)
                + ownedExport(declaration, length.name(), array.name(), component,
                        array.name() + ".resize(count, " + zero((Primitive) component) + ");", result);
    }

    private static String ownedExport(String declaration, String length, String array, Type component,
                                      String initialization, String result) {
        // The Java binding checks the sign and the memory budget first; the kernel repeats the checks
        // so that the export is safe to call directly. Allocation failure is reported, never retried.
        return """
                #[no_mangle]
                pub extern "C" %s {
                    if %s < 0 {
                        return RjcResult::fault(JavaFault::NegativeArraySize(%s));
                    }
                    let count = %s as usize;
                    let mut %s = Vec::<%s>::new();
                    if %s.try_reserve_exact(count).is_err() {
                        return RjcResult::fault(JavaFault::OutOfMemory(
                            (count as i64).checked_mul(%d).unwrap_or(-1)));
                    }
                    %s
                    %s
                }
                """.formatted(declaration, length, length, length, array,
                type(component), array, size(component), initialization, result);
    }

    /** The value a local holds before its first store; Java's definite assignment makes it unobservable. */
    static String initial(Type type) {
        return switch (type) {
            case Primitive primitive -> zero(primitive);
            case RustValue value -> value.initial();
            case ValueRecord record -> record.name() + " { " + IntStream.range(0, record.fields().size())
                    .mapToObj(index -> "field" + index + ": " + initial(record.fields().get(index))).collect(Collectors.joining(", ")) + " }";
            default -> throw new InvalidIr("a local requires a primitive or a Rust value");
        };
    }

    private static String zero(Primitive type) {
        return switch (type) {
            case BOOL -> "false";
            case F32 -> "0.0_f32";
            case F64 -> "0.0_f64";
            default -> "0_" + type.rustType;
        };
    }
}
