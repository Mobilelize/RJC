//! Functions that glibc before 2.33 has in libc_nonshared.a and not in libc.so.6. Each library gets its own, as from that archive;
//! the functions they call are in every version. Written for RJC from the interface; nothing is copied from glibc.

#![no_std]
#![allow(non_camel_case_types)]
use core::ffi::{c_char, c_int, c_uint, c_void};
use core::ptr::{addr_of, null_mut};

// _STAT_VER of the processor.
#[cfg(target_arch = "x86_64")]
const STAT: c_int = 1;
#[cfg(target_arch = "aarch64")]
const STAT: c_int = 0;
type hook = Option<unsafe extern "C" fn()>;

extern "C" {
    static __dso_handle: u8;
    fn __fxstat64(version: c_int, file: c_int, to: *mut c_void) -> c_int;
    fn __xstat64(version: c_int, path: *const c_char, to: *mut c_void) -> c_int;
    fn __lxstat64(version: c_int, path: *const c_char, to: *mut c_void) -> c_int;
    fn __fxstatat64(version: c_int, folder: c_int, path: *const c_char, to: *mut c_void, flags: c_int) -> c_int;
    fn __xmknod(version: c_int, path: *const c_char, mode: c_uint, device: *const u64) -> c_int;
    fn __xmknodat(version: c_int, folder: c_int, path: *const c_char, mode: c_uint, device: *const u64) -> c_int;
    fn __cxa_atexit(call: hook, argument: *mut c_void, library: *const c_void) -> c_int;
    fn __register_atfork(prepare: hook, parent: hook, child: hook, library: *const c_void) -> c_int;
}

#[no_mangle]
unsafe extern "C" fn fstat64(file: c_int, to: *mut c_void) -> c_int {
    __fxstat64(STAT, file, to)
}
#[no_mangle]
unsafe extern "C" fn fstat(file: c_int, to: *mut c_void) -> c_int {
    __fxstat64(STAT, file, to)
}
#[no_mangle]
unsafe extern "C" fn stat64(path: *const c_char, to: *mut c_void) -> c_int {
    __xstat64(STAT, path, to)
}
#[no_mangle]
unsafe extern "C" fn stat(path: *const c_char, to: *mut c_void) -> c_int {
    __xstat64(STAT, path, to)
}
#[no_mangle]
unsafe extern "C" fn lstat64(path: *const c_char, to: *mut c_void) -> c_int {
    __lxstat64(STAT, path, to)
}
#[no_mangle]
unsafe extern "C" fn lstat(path: *const c_char, to: *mut c_void) -> c_int {
    __lxstat64(STAT, path, to)
}
#[no_mangle]
unsafe extern "C" fn fstatat64(folder: c_int, path: *const c_char, to: *mut c_void, flags: c_int) -> c_int {
    __fxstatat64(STAT, folder, path, to, flags)
}
#[no_mangle]
unsafe extern "C" fn fstatat(folder: c_int, path: *const c_char, to: *mut c_void, flags: c_int) -> c_int {
    __fxstatat64(STAT, folder, path, to, flags)
}
#[no_mangle]
unsafe extern "C" fn mknod(path: *const c_char, mode: c_uint, device: u64) -> c_int {
    __xmknod(0, path, mode, &device)
}
#[no_mangle]
unsafe extern "C" fn mknodat(folder: c_int, path: *const c_char, mode: c_uint, device: u64) -> c_int {
    __xmknodat(0, folder, path, mode, &device)
}
#[no_mangle]
unsafe extern "C" fn atexit(call: hook) -> c_int {
    __cxa_atexit(call, null_mut(), addr_of!(__dso_handle).cast())
}
#[no_mangle]
unsafe extern "C" fn pthread_atfork(prepare: hook, parent: hook, child: hook) -> c_int {
    __register_atfork(prepare, parent, child, addr_of!(__dso_handle).cast())
}
