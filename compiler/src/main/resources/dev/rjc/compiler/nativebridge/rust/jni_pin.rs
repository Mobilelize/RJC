//! Pins and unpins the elements of a Java array through JNI. Appended when an export takes slices (JniBoundary.rust).

// The elements of a Java array of primitives, in place, until __rjc_jni_unpin. Between the two
// the thread makes no other JNI call and does not block (JNI specification, entries 222 and
// 223: GetPrimitiveArrayCritical, ReleasePrimitiveArrayCritical). Null when the JVM cannot
// give them; an exception is then pending.
// Safety: env as above; array is a live reference to an array of primitives.
unsafe fn __rjc_jni_pin(env: RjcJniEnv, array: *mut core::ffi::c_void) -> *mut core::ffi::c_void {
    let get: unsafe extern "system" fn(RjcJniEnv, *mut core::ffi::c_void, *mut u8) -> *mut core::ffi::c_void =
        unsafe { core::mem::transmute((**env)[222]) };
    unsafe { get(env, array, core::ptr::null_mut()) }
}

// Safety: elements is what __rjc_jni_pin returned for this array. keep is false for an array
// that was only read (mode JNI_ABORT).
unsafe fn __rjc_jni_unpin(env: RjcJniEnv, array: *mut core::ffi::c_void, elements: *mut core::ffi::c_void, keep: bool) {
    let release: unsafe extern "system" fn(RjcJniEnv, *mut core::ffi::c_void, *mut core::ffi::c_void, i32) =
        unsafe { core::mem::transmute((**env)[223]) };
    unsafe { release(env, array, elements, if keep { 0 } else { 2 }) };
}

// What the last timed call of this thread took, in nanoseconds: copying its arrays, and the function itself. LendMeter reads both.
thread_local! {
    static RJC_JNI_TIMES: core::cell::Cell<[i64; 2]> = const { core::cell::Cell::new([0; 2]) };
}

fn __rjc_jni_time(timed: Option<std::time::Instant>, which: usize) {
    if let Some(from) = timed {
        let nanos = from.elapsed().as_nanos() as i64;
        RJC_JNI_TIMES.with(|times| {
            let mut now = times.get();
            now[which] = nanos;
            times.set(now);
        });
    }
}
