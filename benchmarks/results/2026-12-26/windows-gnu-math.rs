
/// C's mathematics from the library that Windows has now. The static MinGW library computes some of it with x87 instructions,
/// which are far off for sin and cos of large arguments. LLVM makes one call of sincos from a sin and a cos of one value.
mod mathematics {
    #[link(name = "ucrtbase", kind = "raw-dylib")]
    extern "C" {
        fn sin(x: f64) -> f64;
        fn sinf(x: f32) -> f32;
        fn cos(x: f64) -> f64;
        fn cosf(x: f32) -> f32;
        fn tan(x: f64) -> f64;
        fn tanf(x: f32) -> f32;
        fn asin(x: f64) -> f64;
        fn asinf(x: f32) -> f32;
        fn acos(x: f64) -> f64;
        fn acosf(x: f32) -> f32;
        fn atan(x: f64) -> f64;
        fn atanf(x: f32) -> f32;
        fn sinh(x: f64) -> f64;
        fn sinhf(x: f32) -> f32;
        fn cosh(x: f64) -> f64;
        fn coshf(x: f32) -> f32;
        fn tanh(x: f64) -> f64;
        fn tanhf(x: f32) -> f32;
        fn asinh(x: f64) -> f64;
        fn asinhf(x: f32) -> f32;
        fn acosh(x: f64) -> f64;
        fn acoshf(x: f32) -> f32;
        fn atanh(x: f64) -> f64;
        fn atanhf(x: f32) -> f32;
        fn exp(x: f64) -> f64;
        fn expf(x: f32) -> f32;
        fn exp2(x: f64) -> f64;
        fn exp2f(x: f32) -> f32;
        fn expm1(x: f64) -> f64;
        fn expm1f(x: f32) -> f32;
        fn log(x: f64) -> f64;
        fn logf(x: f32) -> f32;
        fn log2(x: f64) -> f64;
        fn log2f(x: f32) -> f32;
        fn log10(x: f64) -> f64;
        fn log10f(x: f32) -> f32;
        fn log1p(x: f64) -> f64;
        fn log1pf(x: f32) -> f32;
        fn cbrt(x: f64) -> f64;
        fn cbrtf(x: f32) -> f32;
        fn tgamma(x: f64) -> f64;
        fn tgammaf(x: f32) -> f32;
        fn lgamma(x: f64) -> f64;
        fn lgammaf(x: f32) -> f32;
        fn erf(x: f64) -> f64;
        fn erff(x: f32) -> f32;
        fn erfc(x: f64) -> f64;
        fn erfcf(x: f32) -> f32;
        fn pow(x: f64, y: f64) -> f64;
        fn powf(x: f32, y: f32) -> f32;
        fn atan2(x: f64, y: f64) -> f64;
        fn atan2f(x: f32, y: f32) -> f32;
        fn hypot(x: f64, y: f64) -> f64;
        fn fmod(x: f64, y: f64) -> f64;
        fn fmodf(x: f32, y: f32) -> f32;
        fn fdim(x: f64, y: f64) -> f64;
        fn fdimf(x: f32, y: f32) -> f32;
        fn remainder(x: f64, y: f64) -> f64;
        fn remainderf(x: f32, y: f32) -> f32;
        fn fma(x: f64, y: f64, z: f64) -> f64;
        fn fmaf(x: f32, y: f32, z: f32) -> f32;
    }
    type One<T> = unsafe extern "C" fn(T) -> T;
    type Two<T> = unsafe extern "C" fn(T, T) -> T;
    #[used]
    static ONE_F64: [One<f64>; 24] = [sin, cos, tan, asin, acos, atan, sinh, cosh, tanh, asinh, acosh, atanh, exp, exp2, expm1, log, log2, log10, log1p, cbrt, tgamma, lgamma, erf, erfc];
    #[used]
    static TWO_F64: [Two<f64>; 6] = [pow, atan2, hypot, fmod, fdim, remainder];
    #[used]
    static FMA_F64: unsafe extern "C" fn(f64, f64, f64) -> f64 = fma;
    #[no_mangle]
    unsafe extern "C" fn sincos(x: f64, s: *mut f64, c: *mut f64) {
        // Read as volatile, so that LLVM does not make a call of sincos from these.
        let all = (&raw const ONE_F64).read_volatile();
        *s = all[0](x);
        *c = all[1](x);
    }
    #[used]
    static ONE_F32: [One<f32>; 24] = [sinf, cosf, tanf, asinf, acosf, atanf, sinhf, coshf, tanhf, asinhf, acoshf, atanhf, expf, exp2f, expm1f, logf, log2f, log10f, log1pf, cbrtf, tgammaf, lgammaf, erff, erfcf];
    #[used]
    static TWO_F32: [Two<f32>; 5] = [powf, atan2f, fmodf, fdimf, remainderf];
    #[used]
    static FMA_F32: unsafe extern "C" fn(f32, f32, f32) -> f32 = fmaf;
    #[no_mangle]
    unsafe extern "C" fn sincosf(x: f32, s: *mut f32, c: *mut f32) {
        // Read as volatile, so that LLVM does not make a call of sincos from these.
        let all = (&raw const ONE_F32).read_volatile();
        *s = all[0](x);
        *c = all[1](x);
    }
}
