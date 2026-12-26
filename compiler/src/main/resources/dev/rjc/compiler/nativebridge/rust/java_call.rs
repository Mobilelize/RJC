//! Native code calls @Jvm methods: what the function of each such method (JavaMethodCalls.rust) uses. Appended when a native
//! method calls Java. Through JNI, or through function pointers that the binding class gave (dev.rjc.runtime.bridge.JavaCalls).

type RjcJavaEnv = *mut *const [*const core::ffi::c_void; 229];

/// The native method that is running on this thread: its JNI environment and binding class, null where the JVM called without
/// JNI; and what a Java method threw that ends it.
#[derive(Clone, Copy)]
struct RjcJavaCaller {
    env: RjcJavaEnv,
    class: *mut core::ffi::c_void,
    thrown: *mut core::ffi::c_void,
}

const RJC_NO_JNI: RjcJavaCaller = RjcJavaCaller { env: core::ptr::null_mut(), class: core::ptr::null_mut(), thrown: core::ptr::null_mut() };

thread_local! {
    static RJC_JAVA: core::cell::Cell<RjcJavaCaller> = const { core::cell::Cell::new(RJC_NO_JNI) };
    // The lowest address of the stack of this thread, and 0 where it is not known; asked once.
    static RJC_STACK: core::cell::OnceCell<usize> = const { core::cell::OnceCell::new() };
}

/// An argument that is no primitive has two forms: JNI takes a Java byte[], a function pointer an address and a length.
enum RjcJavaValue<'a> {
    Bits(i64),
    #[allow(dead_code)]
    Text(&'a str),
}

/// A JNI function runs a native method that may call Java. Returns the caller before it, for __rjc_java_leave.
#[allow(dead_code)]
fn __rjc_java_enter(env: RjcJavaEnv, class: *mut core::ffi::c_void) -> RjcJavaCaller {
    RJC_JAVA.with(|caller| caller.replace(RjcJavaCaller { env, class, thrown: core::ptr::null_mut() }))
}

/// Ends it. When a Java method ended the native one, its exception is pending again, and the JNI function returns at once.
///
/// # Safety
///
/// env is that of the running JNI function, which holds no array and has no exception pending.
#[allow(dead_code)]
unsafe fn __rjc_java_leave(env: RjcJavaEnv, before: RjcJavaCaller, status: i64) -> bool {
    let caller = RJC_JAVA.with(|caller| caller.replace(before));
    if status != RJC_STATUS_JAVA || caller.thrown.is_null() {
        return false;
    }
    // Entry 13 is Throw (JNI specification).
    let throw: unsafe extern "system" fn(RjcJavaEnv, *mut core::ffi::c_void) -> i32 = unsafe { core::mem::transmute((**env)[13]) };
    unsafe { throw(env, caller.thrown) };
    true
}

/// Takes a pending exception of this JNI environment, if there is one, for __rjc_java_leave.
unsafe fn __rjc_java_threw(env: RjcJavaEnv) -> Result<(), JavaFault> {
    // Entries 15 and 17 are ExceptionOccurred and ExceptionClear.
    let occurred: unsafe extern "system" fn(RjcJavaEnv) -> *mut core::ffi::c_void = unsafe { core::mem::transmute((**env)[15]) };
    let thrown = unsafe { occurred(env) };
    if thrown.is_null() {
        return Ok(());
    }
    let clear: unsafe extern "system" fn(RjcJavaEnv) = unsafe { core::mem::transmute((**env)[17]) };
    unsafe { clear(env) };
    RJC_JAVA.with(|caller| caller.set(RjcJavaCaller { thrown, ..caller.get() }));
    Err(JavaFault::Java)
}

/// Calls the static method through JNI. Its result is a long, or with object a reference that the caller deletes.
///
/// # Safety
///
/// caller is that of the running JNI function on this thread, and the binding class has the method with this signature.
unsafe fn __rjc_java_jni<const N: usize>(
    caller: RjcJavaCaller,
    id: &core::sync::atomic::AtomicPtr<core::ffi::c_void>,
    name: &core::ffi::CStr,
    signature: &core::ffi::CStr,
    values: [RjcJavaValue; N],
    object: bool,
) -> Result<i64, JavaFault> {
    use core::ffi::{c_char, c_void};
    use core::sync::atomic::Ordering;
    let env = caller.env;
    let table = unsafe { &**env };
    let mut method = id.load(Ordering::Relaxed);
    if method.is_null() {
        // Entry 113 is GetStaticMethodID. The method stays valid as long as the class, whose loader also holds this library.
        let find: unsafe extern "system" fn(RjcJavaEnv, *mut c_void, *const c_char, *const c_char) -> *mut c_void =
            unsafe { core::mem::transmute(table[113]) };
        method = unsafe { find(env, caller.class, name.as_ptr(), signature.as_ptr()) };
        unsafe { __rjc_java_threw(env)? };
        id.store(method, Ordering::Relaxed);
    }
    // Entry 23 is DeleteLocalRef: a loop of calls must not fill the table of references of the native method.
    let delete: unsafe extern "system" fn(RjcJavaEnv, *mut c_void) = unsafe { core::mem::transmute(table[23]) };
    let mut words = [0i64; N];
    let mut made = [core::ptr::null_mut::<c_void>(); N];
    let mut failed = Ok(());
    for (index, value) in values.iter().enumerate() {
        words[index] = match value {
            RjcJavaValue::Bits(bits) => *bits,
            RjcJavaValue::Text(text) => {
                // Entries 176 and 208 are NewByteArray and SetByteArrayRegion.
                let array: unsafe extern "system" fn(RjcJavaEnv, i32) -> *mut c_void = unsafe { core::mem::transmute(table[176]) };
                let fill: unsafe extern "system" fn(RjcJavaEnv, *mut c_void, i32, i32, *const u8) =
                    unsafe { core::mem::transmute(table[208]) };
                let bytes = unsafe { array(env, text.len() as i32) };
                failed = unsafe { __rjc_java_threw(env) };
                if failed.is_err() {
                    break;
                }
                made[index] = bytes;
                unsafe { fill(env, bytes, 0, text.len() as i32, text.as_ptr()) };
                bytes as i64
            }
        };
    }
    // Entries 116 and 134 are CallStaticObjectMethodA and CallStaticLongMethodA, which read 64 bits for each argument.
    let result = if failed.is_err() {
        0
    } else if object {
        let call: unsafe extern "system" fn(RjcJavaEnv, *mut c_void, *mut c_void, *const i64) -> *mut c_void =
            unsafe { core::mem::transmute(table[116]) };
        (unsafe { call(env, caller.class, method, words.as_ptr()) }) as i64
    } else {
        let call: unsafe extern "system" fn(RjcJavaEnv, *mut c_void, *mut c_void, *const i64) -> i64 =
            unsafe { core::mem::transmute(table[134]) };
        unsafe { call(env, caller.class, method, words.as_ptr()) }
    };
    if failed.is_ok() {
        failed = unsafe { __rjc_java_threw(env) };
    }
    for array in made {
        if !array.is_null() {
            unsafe { delete(env, array) };
        }
    }
    failed.map(|()| result)
}

/// The String in a byte[] of UTF-8 that a method returned, and the end of that reference.
///
/// # Safety
///
/// array is a live reference to a byte[] of this JNI environment.
#[allow(dead_code)]
unsafe fn __rjc_java_bytes(env: RjcJavaEnv, array: i64) -> Result<String, JavaFault> {
    use core::ffi::c_void;
    let table = unsafe { &**env };
    let array = array as *mut c_void;
    // Entries 171, 200 and 23 are GetArrayLength, GetByteArrayRegion and DeleteLocalRef.
    let length: unsafe extern "system" fn(RjcJavaEnv, *mut c_void) -> i32 = unsafe { core::mem::transmute(table[171]) };
    let read: unsafe extern "system" fn(RjcJavaEnv, *mut c_void, i32, i32, *mut u8) = unsafe { core::mem::transmute(table[200]) };
    let delete: unsafe extern "system" fn(RjcJavaEnv, *mut c_void) = unsafe { core::mem::transmute(table[23]) };
    let mut bytes = vec![0u8; unsafe { length(env, array) } as usize];
    unsafe { read(env, array, 0, bytes.len() as i32, bytes.as_mut_ptr()) };
    unsafe { delete(env, array) };
    String::from_utf8(bytes).map_err(|_| JavaFault::Panic)
}

/// The function pointer of a method, when the stack has room for Java code. The JVM ends the process when an exception
/// leaves a function that native code called, also the StackOverflowError it throws before the function's first line.
fn __rjc_java_pointer(function: &core::sync::atomic::AtomicPtr<core::ffi::c_void>) -> Result<*mut core::ffi::c_void, JavaFault> {
    // More than the zones that the JVM keeps free at the end of a stack: 48 KiB on Windows (StackShadowPages and the others).
    const ROOM: usize = 160 << 10;
    let here = 0u8;
    let end = RJC_STACK.with(|stack| *stack.get_or_init(__rjc_stack_end));
    if (&raw const here as usize).saturating_sub(end) < ROOM {
        return Err(JavaFault::Java);
    }
    let function = function.load(core::sync::atomic::Ordering::Acquire);
    if function.is_null() {
        return Err(JavaFault::Panic);
    }
    Ok(function)
}

#[cfg(windows)]
fn __rjc_stack_end() -> usize {
    extern "system" {
        fn GetCurrentThreadStackLimits(low: *mut usize, high: *mut usize);
    }
    let (mut low, mut high) = (0, 0);
    // Safety: writes the two addresses, Windows 8 and later.
    unsafe { GetCurrentThreadStackLimits(&mut low, &mut high) };
    low
}

#[cfg(target_os = "linux")]
fn __rjc_stack_end() -> usize {
    use core::ffi::c_void;
    extern "C" {
        fn pthread_self() -> usize;
        fn pthread_getattr_np(thread: usize, attributes: *mut c_void) -> i32;
        fn pthread_attr_getstack(attributes: *const c_void, low: *mut *mut c_void, size: *mut usize) -> i32;
        fn pthread_attr_destroy(attributes: *mut c_void) -> i32;
    }
    // pthread_attr_t has at most 64 bytes on the 64-bit targets.
    let mut attributes = [0u64; 16];
    let attributes = attributes.as_mut_ptr().cast::<c_void>();
    let (mut low, mut size) = (core::ptr::null_mut(), 0);
    // Safety: the attributes are initialized by the first call, read by the second and given up by the third.
    unsafe {
        if pthread_getattr_np(pthread_self(), attributes) == 0 {
            pthread_attr_getstack(attributes, &mut low, &mut size);
            pthread_attr_destroy(attributes);
        }
    }
    low as usize
}

#[cfg(target_os = "macos")]
fn __rjc_stack_end() -> usize {
    extern "C" {
        fn pthread_self() -> usize;
        fn pthread_get_stackaddr_np(thread: usize) -> usize;
        fn pthread_get_stacksize_np(thread: usize) -> usize;
    }
    // Safety: both read what the system knows of the running thread; the address is the highest one.
    unsafe { pthread_get_stackaddr_np(pthread_self()) - pthread_get_stacksize_np(pthread_self()) }
}

#[cfg(not(any(windows, target_os = "linux", target_os = "macos")))]
fn __rjc_stack_end() -> usize {
    0
}
