//! What counts and holds the objects and collections of Java code that several threads may reach. java_alone.rs is the form for the
//! others; Counting decides when the program is compiled.

#[allow(unused_imports, dead_code)]
mod rjc_sync {
    pub use std::sync::{atomic, Arc, OnceLock, RwLock, RwLockReadGuard, RwLockWriteGuard, TryLockError};

    /** A field that holds a reference. Nothing panics while it is locked. */
    #[derive(Default)]
    pub struct RjcSlot<T>(RwLock<T>);

    impl<T: Clone> RjcSlot<T> {
        #[inline]
        pub fn get(&self) -> T {
            self.0.read().unwrap_or_else(|error| error.into_inner()).clone()
        }
        /** Gives the old value. */
        #[inline]
        pub fn put(&self, value: T) -> T {
            std::mem::replace(&mut *self.0.write().unwrap_or_else(|error| error.into_inner()), value)
        }
    }

    impl<T> RjcSlot<Option<T>> {
        #[inline]
        pub fn none(&self) -> bool {
            self.0.read().unwrap_or_else(|error| error.into_inner()).is_none()
        }
        #[inline]
        pub fn empty(&mut self) -> bool {
            self.0.get_mut().unwrap_or_else(|error| error.into_inner()).is_none()
        }
    }
}
