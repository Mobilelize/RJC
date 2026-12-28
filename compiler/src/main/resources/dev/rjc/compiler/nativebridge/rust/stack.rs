//! Where the stack of a thread ends: for native methods that call themselves, and for calls of Java methods.

thread_local! {
    // The lowest address of the stack of this thread, and 0 where it is not known; asked once.
    static RJC_STACK: core::cell::OnceCell<usize> = const { core::cell::OnceCell::new() };
    // Below this address a method that calls itself ends with an exception; the highest address before the first such call.
    static RJC_STACK_FLOOR: core::cell::Cell<usize> = const { core::cell::Cell::new(usize::MAX) };
}

/// The address that the stack has reached. The address of a local leaves the function here, as far as LLVM knows, so each call
/// keeps a frame of its own: without that LLVM makes a loop of a method that calls itself for ever, and the loop never ends.
#[allow(dead_code)]
#[inline(always)]
fn __rjc_stack_pointer() -> usize {
    let local = core::mem::MaybeUninit::<u8>::uninit();
    let mut here = &raw const local as usize;
    // Safety: no instruction, only a value that LLVM does not see through.
    unsafe { core::arch::asm!("/* {} */", inout(reg) here, options(nomem, nostack, preserves_flags)) };
    here
}

/// The first line of a method that can call itself: Java's StackOverflowError before the stack ends, which would end the process.
#[allow(dead_code)]
#[inline(always)]
fn __rjc_deeper() -> Result<(), JavaFault> {
    let here = __rjc_stack_pointer();
    // The floor of a thread that has not asked yet is above every address.
    if here > RJC_STACK_FLOOR.get() {
        return Ok(());
    }
    __rjc_deepest(here)
}

/// The same in a method that ends with no other exception: this one unwinds to the entry, and the calls stay plain calls.
#[allow(dead_code)]
#[inline(always)]
fn __rjc_deeper_or_unwind() {
    let here = __rjc_stack_pointer();
    if here <= RJC_STACK_FLOOR.get() {
        __rjc_unwind_deepest(here);
    }
}

#[allow(dead_code)]
#[cold]
#[inline(never)]
fn __rjc_unwind_deepest(here: usize) {
    __rjc_raise(__rjc_deepest(here))
}

#[allow(dead_code)]
#[cold]
#[inline(never)]
fn __rjc_deepest(here: usize) -> Result<(), JavaFault> {
    // Room for the functions that such a method calls, for a call of Java (java_call.rs) and for the zones of the JVM.
    const LEAST: usize = 176 << 10;
    const MOST: usize = 256 << 10;
    if RJC_STACK_FLOOR.get() == usize::MAX {
        let end = RJC_STACK.with(|stack| *stack.get_or_init(__rjc_stack_end));
        let floor = if end == 0 { 1 } else { end + (here.saturating_sub(end) / 2).clamp(LEAST, MOST) };
        RJC_STACK_FLOOR.set(floor);
        if here > floor {
            return Ok(());
        }
    }
    Err(__rjc_thrown(RJC_KIND_STACK_OVERFLOW, None))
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
