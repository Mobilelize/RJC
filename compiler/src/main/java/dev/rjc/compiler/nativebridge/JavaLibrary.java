package dev.rjc.compiler.nativebridge;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Static methods of java.lang that native code replaces by a Rust expression with the same result:
 * the one definition of each. JavaLibraryTest runs every row against the JVM.
 *
 * <p>Rust functions that only look alike are not used: Rust's {@code f64::min} drops a NaN and its
 * {@code round} breaks ties away from zero, so those rows spell out Java's rule. min and max order
 * their arguments by sign and have no branch, so that rustc turns a loop of them into SIMD code.
 *
 * <p>An approximate row computes a function whose result Java leaves open within an error bound,
 * such as {@link Math#sin}. The special cases (NaN, infinities, zeros) are those of Java's
 * specification; the last bits may differ from a JVM, as they may between two JVMs. Where the
 * platform's function missed Java's bound in our measurement (exp near 0, expm1, cbrt, hypot), the row has its
 * own computation. StrictMath promises the exact bits, so it has no
 * approximate rows.
 */
final class JavaLibrary {
    /** The row with $INT{e} and $LONG{e} written out; e may hold braces in pairs. */
    private static String narrowings(String line) {
        for (var target : new Primitive[] {Primitive.I32, Primitive.I64}) {
            String marker = target == Primitive.I32 ? "$INT{" : "$LONG{";
            for (int at = line.indexOf(marker); at >= 0; at = line.indexOf(marker)) {
                int end = at + marker.length();
                for (int depth = 1; depth > 0; end++) {
                    if (line.charAt(end) == '{') depth++;
                    else if (line.charAt(end) == '}') depth--;
                }
                String inner = line.substring(at + marker.length(), end - 1);
                Primitive source = line.contains("(double)") ? Primitive.F64 : Primitive.F32;
                line = line.substring(0, at) + RustRegionSource.floatToInteger("(" + inner + ")", source, target) + line.substring(end);
            }
        }
        return line;
    }

    record Method(String owner, String name, List<Primitive> parameters, Primitive result, boolean fallible, boolean approximate,
                  String rustName, String rustSource) {
        String key() { return JavaLibrary.key(owner, name, parameters); }
    }

    /**
     * {@code owners.name(parameters)result; ... = expression}. Every declaration before the sign
     * has the expression, with {@code $T} for the Rust type of the first parameter. The parameters
     * are a, b and c. {@code =?} starts an expression of type Result with a JavaFault, {@code =~}
     * an approximate one. {@code $INT{e}} and {@code $LONG{e}} narrow the float e of the first parameter's type as Java's cast
     * does, in the form of {@link RustRegionSource#floatToInteger}.
     */
    private static final String TABLE = """
            Math,StrictMath.abs(int)int; Math,StrictMath.abs(long)long = a.wrapping_abs()
            Math,StrictMath.abs(float)float; Math,StrictMath.abs(double)double = a.abs()
            Math,StrictMath,Integer.max(int,int)int; Math,StrictMath,Long.max(long,long)long = a.max(b)
            Math,StrictMath,Integer.min(int,int)int; Math,StrictMath,Long.min(long,long)long = a.min(b)
            Math,StrictMath,Float.max(float,float)float; Math,StrictMath,Double.max(double,double)double = { let (x, y) = if a.is_sign_negative() { (a, b) } else { (b, a) }; let most = if x > y { x } else { y }; if x.is_nan() { x } else { most } }
            Math,StrictMath,Float.min(float,float)float; Math,StrictMath,Double.min(double,double)double = { let (x, y) = if a.is_sign_negative() { (b, a) } else { (a, b) }; let least = if x < y { x } else { y }; if x.is_nan() { x } else { least } }
            Integer.sum(int,int)int; Long.sum(long,long)long = a.wrapping_add(b)
            Float.sum(float,float)float; Double.sum(double,double)double = a + b

            Math,StrictMath.sqrt(double)double = a.sqrt()
            Math,StrictMath.floor(double)double = a.floor()
            Math,StrictMath.ceil(double)double = a.ceil()
            Math,StrictMath.rint(double)double = a.round_ties_even()
            Math,StrictMath.round(float)int = { let floor = a.floor(); $INT{if a - floor >= 0.5 { floor + 1.0 } else { floor }} }
            Math,StrictMath.round(double)long = { let floor = a.floor(); $LONG{if a - floor >= 0.5 { floor + 1.0 } else { floor }} }
            Math,StrictMath.fma(float,float,float)float; Math,StrictMath.fma(double,double,double)double = a.mul_add(b, c)
            Math,StrictMath.signum(float)float; Math,StrictMath.signum(double)double = if a == 0.0 || a.is_nan() { a } else { a.signum() }
            Math.copySign(float,float)float; Math.copySign(double,double)double = a.copysign(b)
            Math,StrictMath.ulp(float)float; Math,StrictMath.ulp(double)double = { let size = a.abs(); if !size.is_finite() { size } else if size == $T::MAX { size - size.next_down() } else { size.next_up() - size } }
            Math,StrictMath.nextUp(float)float; Math,StrictMath.nextUp(double)double = a.next_up()
            Math,StrictMath.nextDown(float)float; Math,StrictMath.nextDown(double)double = a.next_down()
            Math,StrictMath.nextAfter(float,double)float; Math,StrictMath.nextAfter(double,double)double = { let from = f64::from(a); if from > b { a.next_down() } else if from < b { a.next_up() } else if from == b { b as $T } else { $T::NAN } }
            Math,StrictMath.getExponent(float)int = ((a.to_bits() >> 23) & 0xff) as i32 - 127
            Math,StrictMath.getExponent(double)int = ((a.to_bits() >> 52) & 0x7ff) as i32 - 1023
            Math,StrictMath.scalb(float,int)float = { let power = b.clamp(-300, 300); (f64::from(a) * f64::from_bits(((power + 1023) as u64) << 52)) as f32 }
            Math,StrictMath.scalb(double,int)double = { let (mut value, mut power) = (a, b.clamp(-2200, 2200)); while power > 1023 { value *= f64::from_bits(2046u64 << 52); power -= 1023; } while power < -1022 { value *= f64::from_bits(54u64 << 52); power += 969; } value * f64::from_bits(((power + 1023) as u64) << 52) }
            Math,StrictMath.toRadians(double)double = a * 0.017453292519943295
            Math,StrictMath.toDegrees(double)double = a * 57.29577951308232

            Math,StrictMath.addExact(int,int)int =? a.checked_add(b).ok_or(JavaFault::Overflow(0))
            Math,StrictMath.addExact(long,long)long =? a.checked_add(b).ok_or(JavaFault::Overflow(1))
            Math,StrictMath.subtractExact(int,int)int =? a.checked_sub(b).ok_or(JavaFault::Overflow(0))
            Math,StrictMath.subtractExact(long,long)long =? a.checked_sub(b).ok_or(JavaFault::Overflow(1))
            Math,StrictMath.multiplyExact(int,int)int =? a.checked_mul(b).ok_or(JavaFault::Overflow(0))
            Math,StrictMath.multiplyExact(long,int)long; Math,StrictMath.multiplyExact(long,long)long =? a.checked_mul(i64::from(b)).ok_or(JavaFault::Overflow(1))
            Math,StrictMath.incrementExact(int)int =? a.checked_add(1).ok_or(JavaFault::Overflow(0))
            Math,StrictMath.incrementExact(long)long =? a.checked_add(1).ok_or(JavaFault::Overflow(1))
            Math,StrictMath.decrementExact(int)int =? a.checked_sub(1).ok_or(JavaFault::Overflow(0))
            Math,StrictMath.decrementExact(long)long =? a.checked_sub(1).ok_or(JavaFault::Overflow(1))
            Math,StrictMath.negateExact(int)int =? a.checked_neg().ok_or(JavaFault::Overflow(0))
            Math,StrictMath.negateExact(long)long =? a.checked_neg().ok_or(JavaFault::Overflow(1))
            Math,StrictMath.absExact(int)int =? a.checked_abs().ok_or(JavaFault::Overflow(2))
            Math,StrictMath.absExact(long)long =? a.checked_abs().ok_or(JavaFault::Overflow(3))
            Math,StrictMath.toIntExact(long)int =? i32::try_from(a).map_err(|_| JavaFault::Overflow(0))
            Math,StrictMath.divideExact(int,int)int =? if b == 0 { Err(JavaFault::DivideByZero) } else { a.checked_div(b).ok_or(JavaFault::Overflow(0)) }
            Math,StrictMath.divideExact(long,long)long =? if b == 0 { Err(JavaFault::DivideByZero) } else { a.checked_div(b).ok_or(JavaFault::Overflow(1)) }
            Math,StrictMath.floorDiv(int,int)int; Math,StrictMath.floorDiv(long,int)long; Math,StrictMath.floorDiv(long,long)long =? if b == 0 { Err(JavaFault::DivideByZero) } else { let by = $T::from(b); let quotient = a.wrapping_div(by); Ok(if a.wrapping_rem(by) != 0 && (a < 0) != (by < 0) { quotient - 1 } else { quotient }) }
            Math,StrictMath.ceilDiv(int,int)int; Math,StrictMath.ceilDiv(long,int)long; Math,StrictMath.ceilDiv(long,long)long =? if b == 0 { Err(JavaFault::DivideByZero) } else { let by = $T::from(b); let quotient = a.wrapping_div(by); Ok(if a.wrapping_rem(by) != 0 && (a < 0) == (by < 0) { quotient + 1 } else { quotient }) }
            Math,StrictMath.floorDivExact(int,int)int =? if b == 0 { Err(JavaFault::DivideByZero) } else { let quotient = a.checked_div(b).ok_or(JavaFault::Overflow(0))?; Ok(if a % b != 0 && (a < 0) != (b < 0) { quotient - 1 } else { quotient }) }
            Math,StrictMath.floorDivExact(long,long)long =? if b == 0 { Err(JavaFault::DivideByZero) } else { let quotient = a.checked_div(b).ok_or(JavaFault::Overflow(1))?; Ok(if a % b != 0 && (a < 0) != (b < 0) { quotient - 1 } else { quotient }) }
            Math,StrictMath.ceilDivExact(int,int)int =? if b == 0 { Err(JavaFault::DivideByZero) } else { let quotient = a.checked_div(b).ok_or(JavaFault::Overflow(0))?; Ok(if a % b != 0 && (a < 0) == (b < 0) { quotient + 1 } else { quotient }) }
            Math,StrictMath.ceilDivExact(long,long)long =? if b == 0 { Err(JavaFault::DivideByZero) } else { let quotient = a.checked_div(b).ok_or(JavaFault::Overflow(1))?; Ok(if a % b != 0 && (a < 0) == (b < 0) { quotient + 1 } else { quotient }) }
            Math,StrictMath.floorMod(int,int)int; Math,StrictMath.floorMod(long,long)long =? if b == 0 { Err(JavaFault::DivideByZero) } else { let rest = a.wrapping_rem(b); Ok(if rest != 0 && (rest < 0) != (b < 0) { rest + b } else { rest }) }
            Math,StrictMath.floorMod(long,int)int =? if b == 0 { Err(JavaFault::DivideByZero) } else { let by = i64::from(b); let rest = a.wrapping_rem(by); Ok((if rest != 0 && (rest < 0) != (by < 0) { rest + by } else { rest }) as i32) }
            Math,StrictMath.ceilMod(int,int)int; Math,StrictMath.ceilMod(long,long)long =? if b == 0 { Err(JavaFault::DivideByZero) } else { let rest = a.wrapping_rem(b); Ok(if rest != 0 && (rest < 0) == (b < 0) { rest - b } else { rest }) }
            Math,StrictMath.ceilMod(long,int)int =? if b == 0 { Err(JavaFault::DivideByZero) } else { let by = i64::from(b); let rest = a.wrapping_rem(by); Ok((if rest != 0 && (rest < 0) == (by < 0) { rest - by } else { rest }) as i32) }
            Math,StrictMath.multiplyFull(int,int)long = i64::from(a) * i64::from(b)
            Math,StrictMath.multiplyHigh(long,long)long = ((i128::from(a) * i128::from(b)) >> 64) as i64
            Math,StrictMath.unsignedMultiplyHigh(long,long)long = ((u128::from(a as u64) * u128::from(b as u64)) >> 64) as i64

            Math.sin(double)double =~ a.sin()
            Math.cos(double)double =~ a.cos()
            Math.tan(double)double =~ a.tan()
            Math.asin(double)double =~ a.asin()
            Math.acos(double)double =~ a.acos()
            Math.atan(double)double =~ a.atan()
            Math.atan2(double,double)double =~ a.atan2(b)
            Math.sinh(double)double =~ a.sinh()
            Math.cosh(double)double =~ a.cosh()
            Math.tanh(double)double =~ a.tanh()
            Math.exp(double)double =~ if a.abs() < 1e-7 { 1.0 + (a + a * a * 0.5) } else { a.exp() }
            Math.expm1(double)double =~ __rjc_libm_expm1::expm1(a)
            Math.log(double)double =~ a.ln()
            Math.log10(double)double =~ a.log10()
            Math.log1p(double)double =~ a.ln_1p()
            Math.cbrt(double)double =~ if a == 0.0 || !a.is_finite() { a } else { let (value, back) = if a.abs() < 1e-200 { (a * f64::from_bits(1323u64 << 52), f64::from_bits(923u64 << 52)) } else if a.abs() > 1e200 { (a * f64::from_bits(723u64 << 52), f64::from_bits(1123u64 << 52)) } else { (a, 1.0) }; let root = value.cbrt(); let square = root * root; let cube = square * root; let rest = square.mul_add(root, -cube) + root.mul_add(root, -square) * root; (root - ((cube - value) + rest) / (3.0 * square)) * back }
            Math.hypot(double,double)double =~ { let (big, small) = if a.abs() > b.abs() { (a.abs(), b.abs()) } else { (b.abs(), a.abs()) }; if big.is_infinite() || small.is_infinite() { f64::INFINITY } else if a.is_nan() || b.is_nan() { f64::NAN } else if small == 0.0 || small < big * f64::from_bits(963u64 << 52) { big + small } else { let (scale, back) = if big > 1e150 { (f64::from_bits(323u64 << 52), f64::from_bits(1723u64 << 52)) } else if big < 1e-120 { (f64::from_bits(1723u64 << 52), f64::from_bits(323u64 << 52)) } else { (1.0, 1.0) }; let (x, y) = (big * scale, small * scale); let (p, q) = (x * x, y * y); let sum = p + q; let rest = ((p - sum) + q) + (x.mul_add(x, -p) + y.mul_add(y, -q)); let root = sum.sqrt(); (root + ((-root).mul_add(root, sum) + rest) / (2.0 * root)) * back } }
            Math.pow(double,double)double =~ if b.is_nan() || a.abs() == 1.0 && b.is_infinite() { f64::NAN } else { a.powf(b) }

            Integer.bitCount(int)int; Long.bitCount(long)int = a.count_ones() as i32
            Integer.numberOfLeadingZeros(int)int; Long.numberOfLeadingZeros(long)int = a.leading_zeros() as i32
            Integer.numberOfTrailingZeros(int)int; Long.numberOfTrailingZeros(long)int = a.trailing_zeros() as i32
            Integer.reverse(int)int; Long.reverse(long)long = a.reverse_bits()
            Integer.reverseBytes(int)int; Long.reverseBytes(long)long; Short.reverseBytes(short)short; Character.reverseBytes(char)char = a.swap_bytes()
            Integer.rotateLeft(int,int)int; Long.rotateLeft(long,int)long = a.rotate_left(b as u32 % $T::BITS)
            Integer.rotateRight(int,int)int; Long.rotateRight(long,int)long = a.rotate_right(b as u32 % $T::BITS)
            Integer.highestOneBit(int)int; Long.highestOneBit(long)long = if a == 0 { 0 } else { $T::MIN.rotate_right(a.leading_zeros()) }
            Integer.lowestOneBit(int)int; Long.lowestOneBit(long)long = a & a.wrapping_neg()
            Integer.signum(int)int = a.signum()
            Long.signum(long)int = a.signum() as i32
            Integer.compare(int,int)int; Long.compare(long,long)int = i32::from(a > b) - i32::from(a < b)
            Short.compare(short,short)int; Byte.compare(byte,byte)int; Character.compare(char,char)int = i32::from(a) - i32::from(b)
            Integer.compareUnsigned(int,int)int = i32::from(a as u32 > b as u32) - i32::from((a as u32) < b as u32)
            Long.compareUnsigned(long,long)int = i32::from(a as u64 > b as u64) - i32::from((a as u64) < b as u64)
            Integer.divideUnsigned(int,int)int =? (a as u32).checked_div(b as u32).map(|value| value as i32).ok_or(JavaFault::DivideByZero)
            Long.divideUnsigned(long,long)long =? (a as u64).checked_div(b as u64).map(|value| value as i64).ok_or(JavaFault::DivideByZero)
            Integer.remainderUnsigned(int,int)int =? (a as u32).checked_rem(b as u32).map(|value| value as i32).ok_or(JavaFault::DivideByZero)
            Long.remainderUnsigned(long,long)long =? (a as u64).checked_rem(b as u64).map(|value| value as i64).ok_or(JavaFault::DivideByZero)
            Integer.toUnsignedLong(int)long = i64::from(a as u32)
            Byte.toUnsignedInt(byte)int = i32::from(a as u8)
            Byte.toUnsignedLong(byte)long = i64::from(a as u8)
            Short.toUnsignedInt(short)int = i32::from(a as u16)
            Short.toUnsignedLong(short)long = i64::from(a as u16)
            Byte.compareUnsigned(byte,byte)int = i32::from(a as u8) - i32::from(b as u8)
            Short.compareUnsigned(short,short)int = i32::from(a as u16) - i32::from(b as u16)
            Integer.compress(int,int)int; Long.compress(long,long)long = { let (mut mask, mut to, mut out) = (b, 0, 0); while mask != 0 { out |= ((a >> mask.trailing_zeros()) & 1) << to; to += 1; mask &= mask.wrapping_sub(1); } out }
            Integer.expand(int,int)int; Long.expand(long,long)long = { let (mut mask, mut from, mut out) = (b, 0, 0); while mask != 0 { out |= ((a >> from) & 1) << mask.trailing_zeros(); from += 1; mask &= mask.wrapping_sub(1); } out }
            Float.float16ToFloat(short)float = { let bits = u32::from(a as u16); let (size, part) = ((bits >> 10) & 31, bits & 0x3ff); f32::from_bits((bits & 0x8000) << 16 | match size { 0 => (part as f32 * f32::from_bits(0x33800000)).to_bits(), 31 => 0x7f800000 | part << 13 | if part == 0 { 0 } else { 0x400000 }, _ => (size + 112) << 23 | part << 13 }) }
            Float.floatToFloat16(float)short = { let size = a.abs(); let bits = size.to_bits(); let half = if a.is_nan() { 0x7e00 | (bits >> 13) & 0x3ff } else if size >= 65520.0 { 0x7c00 } else if size < f32::from_bits(0x38800000) { (size * 16777216.0).round_ties_even() as u32 } else { let small = bits - (112 << 23); (small + 0xfff + ((small >> 13) & 1)) >> 13 }; (half | (a.to_bits() >> 16) & 0x8000) as u16 as i16 }
            Boolean.compare(boolean,boolean)int = i32::from(a) - i32::from(b)
            Boolean.logicalAnd(boolean,boolean)boolean = a & b
            Boolean.logicalOr(boolean,boolean)boolean = a | b
            Boolean.logicalXor(boolean,boolean)boolean = a ^ b
            Boolean.hashCode(boolean)int = if a { 1231 } else { 1237 }
            Byte.hashCode(byte)int; Short.hashCode(short)int = i32::from(a)
            Integer.hashCode(int)int = a
            Long.hashCode(long)int = (a ^ (a as u64 >> 32) as i64) as i32
            Float.isNaN(float)boolean; Double.isNaN(double)boolean = a.is_nan()
            Float.isInfinite(float)boolean; Double.isInfinite(double)boolean = a.is_infinite()
            Float.isFinite(float)boolean; Double.isFinite(double)boolean = a.is_finite()
            Float.floatToRawIntBits(float)int = a.to_bits() as i32
            Double.doubleToRawLongBits(double)long = a.to_bits() as i64
            Float.floatToIntBits(float)int; Float.hashCode(float)int = if a.is_nan() { 0x7fc00000 } else { a.to_bits() as i32 }
            Double.doubleToLongBits(double)long = if a.is_nan() { 0x7ff8000000000000 } else { a.to_bits() as i64 }
            Double.hashCode(double)int = { let bits = if a.is_nan() { 0x7ff8000000000000 } else { a.to_bits() }; (bits ^ (bits >> 32)) as i32 }
            Float.intBitsToFloat(int)float = f32::from_bits(a as u32)
            Double.longBitsToDouble(long)double = f64::from_bits(a as u64)
            Float.compare(float,float)int = { let key = |value: f32| { let bits = if value.is_nan() { 0x7fc00000 } else { value.to_bits() as i32 }; bits ^ ((((bits >> 31) as u32) >> 1) as i32) }; i32::from(key(a) > key(b)) - i32::from(key(a) < key(b)) }
            Double.compare(double,double)int = { let key = |value: f64| { let bits = if value.is_nan() { 0x7ff8000000000000 } else { value.to_bits() as i64 }; bits ^ ((((bits >> 63) as u64) >> 1) as i64) }; i32::from(key(a) > key(b)) - i32::from(key(a) < key(b)) }
            """;

    /** Methods of Math without a row, by name, and why. JavaLibraryTest requires a row or a reason for each method. */
    static final Map<String, String> MISSING = Map.of(
            "random", "it draws from a generator that the whole JVM shares; pass the number in, or use an own generator",
            "clamp", "it throws an IllegalArgumentException that native code cannot raise yet; use Math.max and Math.min",
            "IEEEremainder", "Rust has no such function; use % or Math.floorMod",
            "multiplyExact", "this form is not supported yet",
            "unsignedMultiplyExact", "this form is not supported yet",
            "powExact", "this form is not supported yet",
            "unsignedPowExact", "this form is not supported yet");

    private static final Map<String, Primitive> TYPES = Map.of("int", Primitive.I32, "long", Primitive.I64, "float", Primitive.F32,
            "double", Primitive.F64, "short", Primitive.I16, "byte", Primitive.I8, "char", Primitive.U16, "boolean", Primitive.BOOL);
    private static final Map<String, Method> METHODS = parse();

    private JavaLibrary() {}

    private static String key(String owner, String name, List<Primitive> parameters) {
        return owner + "." + name + parameters;
    }

    private static Map<String, Method> parse() {
        var methods = new LinkedHashMap<String, Method>();
        for (String line : TABLE.split("\n")) {
            line = narrowings(line);
            if (line.isBlank()) continue;
            int sign = line.indexOf(" =");
            char kind = line.charAt(sign + 2);
            String expression = line.substring(line.indexOf(' ', sign + 1) + 1);
            for (String declaration : line.substring(0, sign).split("; ")) {
                int dot = declaration.indexOf('.'), open = declaration.indexOf('('), close = declaration.indexOf(')');
                String name = declaration.substring(dot + 1, open);
                var parameters = new ArrayList<Primitive>();
                for (String parameter : declaration.substring(open + 1, close).split(",")) parameters.add(TYPES.get(parameter));
                var result = TYPES.get(declaration.substring(close + 1));
                for (String owner : declaration.substring(0, dot).split(",")) {
                    var method = method("java.lang." + owner, name, List.copyOf(parameters), result, kind, expression);
                    if (methods.put(method.key(), method) != null) throw new IllegalStateException("two rows for " + method.key());
                }
            }
        }
        return methods;
    }

    /** Adds the methods that the generated Rust calls, and the functions these are made of. */
    static void write(StringBuilder generated, Collection<String> called) {
        int start = generated.length();
        for (var method : METHODS.values()) {
            if (called.contains(method.rustName())) generated.append(method.rustSource());
        }
        if (generated.indexOf("__rjc_libm_expm1::", start) < 0) return;
        try (var source = JavaLibrary.class.getResourceAsStream("libm-expm1.rs")) {
            generated.append(new String(source.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    private static Method method(String owner, String name, List<Primitive> parameters, Primitive result, char kind, String expression) {
        var rustName = new StringBuilder("__rjc_java_").append(owner.substring(owner.lastIndexOf('.') + 1)).append('_').append(name);
        var declared = new ArrayList<String>();
        for (int index = 0; index < parameters.size(); index++) {
            String type = RustRegionSource.type(parameters.get(index));
            rustName.append('_').append(type);
            declared.add("abc".charAt(index) + ": " + type);
        }
        String value = RustRegionSource.type(result);
        boolean fallible = kind == '?';
        String source = "\n#[inline(always)]\n#[allow(non_snake_case)]\nfn " + rustName + "(" + String.join(", ", declared) + ") -> "
                + (fallible ? "Result<" + value + ", JavaFault>" : value) + " {\n    "
                + expression.replace("$T", RustRegionSource.type(parameters.getFirst())) + "\n}\n";
        return new Method(owner, name, parameters, result, fallible, kind == '~', rustName.toString(), source);
    }

    static Method find(String owner, String name, List<Primitive> parameters) {
        return METHODS.get(key(owner, name, parameters));
    }

    /** Whether some method of the class has a row. */
    static boolean covers(String owner) {
        return METHODS.values().stream().anyMatch(method -> method.owner().equals(owner));
    }

    static Collection<Method> values() {
        return METHODS.values();
    }

    /** Why native code cannot call a method of a covered class. */
    static String refusal(String owner, String name) {
        boolean open = owner.equals("java.lang.StrictMath")
                && METHODS.values().stream().anyMatch(method -> method.approximate() && method.name().equals(name));
        String reason = open ? "StrictMath promises the exact bits of one algorithm, which Rust does not have; use Math." + name
                : owner.endsWith("Math") && MISSING.containsKey(name) ? MISSING.get(name) : "it is not supported yet";
        return "native code cannot call " + owner.substring(owner.lastIndexOf('.') + 1) + "." + name + ": " + reason;
    }
}
