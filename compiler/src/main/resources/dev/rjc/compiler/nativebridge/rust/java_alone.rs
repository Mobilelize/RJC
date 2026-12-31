//! java_sync.rs for a program whose objects and collections only one thread can reach: plain counters and cells, no locks. None of
//! this is Send or Sync, so that rustc refuses a program in which another thread would get one after all.

#[allow(unused_imports, dead_code)]
mod rjc_sync {
    pub use std::cell::{OnceCell as OnceLock, Ref as RwLockReadGuard, RefMut as RwLockWriteGuard};
    pub use std::rc::Rc as Arc;
    use std::sync::PoisonError;
    pub use std::sync::TryLockError;

    pub struct RwLock<T>(std::cell::RefCell<T>);

    impl<T> RwLock<T> {
        #[inline]
        pub fn new(value: T) -> Self {
            RwLock(std::cell::RefCell::new(value))
        }
        #[inline]
        pub fn try_read(&self) -> Result<RwLockReadGuard<'_, T>, TryLockError<RwLockReadGuard<'_, T>>> {
            self.0.try_borrow().map_err(|_| TryLockError::WouldBlock)
        }
        #[inline]
        pub fn try_write(&self) -> Result<RwLockWriteGuard<'_, T>, TryLockError<RwLockWriteGuard<'_, T>>> {
            self.0.try_borrow_mut().map_err(|_| TryLockError::WouldBlock)
        }
        #[inline]
        pub fn read(&self) -> Result<RwLockReadGuard<'_, T>, PoisonError<RwLockReadGuard<'_, T>>> {
            Ok(self.0.borrow())
        }
        #[inline]
        pub fn write(&self) -> Result<RwLockWriteGuard<'_, T>, PoisonError<RwLockWriteGuard<'_, T>>> {
            Ok(self.0.borrow_mut())
        }
    }

    /** A field that holds a reference. */
    #[derive(Default)]
    pub struct RjcSlot<T: Default>(std::cell::Cell<T>);

    impl<T: Clone + Default> RjcSlot<T> {
        #[inline]
        pub fn get(&self) -> T {
            let value = self.0.take();
            let given = value.clone();
            self.0.set(value);
            given
        }
        /** Gives the old value. */
        #[inline]
        pub fn put(&self, value: T) -> T {
            self.0.replace(value)
        }
    }

    impl<T> RjcSlot<Option<T>> {
        #[inline]
        pub fn none(&self) -> bool {
            let value = self.0.take();
            let none = value.is_none();
            self.0.set(value);
            none
        }
        #[inline]
        pub fn empty(&mut self) -> bool {
            self.0.get_mut().is_none()
        }
    }

    pub mod atomic {
        pub use std::sync::atomic::Ordering;

        macro_rules! cells {
            ($($name:ident $value:ty;)*) => {$(
                #[derive(Default)]
                pub struct $name(std::cell::Cell<$value>);

                impl $name {
                    #[inline(always)]
                    pub fn new(value: $value) -> Self {
                        $name(std::cell::Cell::new(value))
                    }
                    #[inline(always)]
                    pub fn load(&self, _: Ordering) -> $value {
                        self.0.get()
                    }
                    #[inline(always)]
                    pub fn store(&self, value: $value, _: Ordering) {
                        self.0.set(value)
                    }
                }
            )*};
        }
        cells! {
            AtomicBool bool; AtomicI8 i8; AtomicI16 i16; AtomicU16 u16; AtomicI32 i32; AtomicI64 i64; AtomicU32 u32; AtomicU64 u64;
        }
    }
}
