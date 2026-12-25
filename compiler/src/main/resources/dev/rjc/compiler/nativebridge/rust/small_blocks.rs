//! The allocator of a library on Windows: small blocks that a thread freed wait for its next allocation of that size, because
//! the heap of Windows takes longer for them than most work on them does (docs/BENCHMARK-RESULTS.md, "Small blocks").
//! Everything else goes to the system allocator as before. A crate of its own (SmallBlocks): inside the library LLVM would
//! inline it, and then neither remove an allocation nobody needs nor show the guarantee check that there is one.

mod rjc_small_blocks {
    use std::alloc::{GlobalAlloc, Layout, System};
    use std::cell::Cell;
    use std::ptr::null_mut;

    /// Class c has the blocks of (c + 1) * STEP bytes, all with this alignment.
    const STEP: usize = 16;
    const CLASSES: usize = 32;
    /// The most bytes a thread keeps of one class: 256 KiB for all of them.
    const KEPT: usize = 8192;

    /// The first free block of each class, which holds the address of the next, and the bytes that are kept.
    struct Free {
        first: [Cell<*mut u8>; CLASSES],
        bytes: [Cell<usize>; CLASSES],
    }

    impl Drop for Free {
        /// The end of the thread. A block freed later finds no list (`try_with`) and goes to the system.
        fn drop(&mut self) {
            for class in 0..CLASSES {
                let mut block = self.first[class].replace(null_mut());
                while !block.is_null() {
                    // Safety: a block in the list came from System.alloc with the layout of its class, has room for
                    // an address (STEP bytes, so aligned), holds that of the next, and nobody else has it.
                    unsafe {
                        let next = block.cast::<*mut u8>().read();
                        System.dealloc(block, layout(class));
                        block = next;
                    }
                }
            }
        }
    }

    thread_local! {
        // std guarantees that thread_local does not use the global allocator (core::alloc::GlobalAlloc, "Re-entrance").
        static FREE: Free = const {
            Free { first: [const { Cell::new(null_mut()) }; CLASSES], bytes: [const { Cell::new(0) }; CLASSES] }
        };
    }

    #[inline]
    fn layout(class: usize) -> Layout {
        // Safety: STEP is a power of two and the size is a multiple of it, at most CLASSES * STEP.
        unsafe { Layout::from_size_align_unchecked((class + 1) * STEP, STEP) }
    }

    /// The class of a request, the same for its allocation and its end; none for a large or more aligned one.
    #[inline]
    fn class(layout: Layout) -> Option<usize> {
        let class = layout.size().wrapping_sub(1) / STEP;
        (class < CLASSES && layout.align() <= STEP).then_some(class)
    }

    pub struct SmallBlocks;

    // Safety: a block belongs to one owner at a time: it is in a list only between dealloc and the next alloc of the same
    // thread. Each block of a class came from the system with the layout of that class and goes back with it. Nothing
    // here panics: class is below CLASSES, and the bytes taken off were added when the block came in.
    unsafe impl GlobalAlloc for SmallBlocks {
        #[inline]
        unsafe fn alloc(&self, wanted: Layout) -> *mut u8 {
            let Some(class) = class(wanted) else { return unsafe { System.alloc(wanted) } };
            let kept = FREE.try_with(|free| {
                let block = free.first[class].get();
                if !block.is_null() {
                    free.first[class].set(unsafe { block.cast::<*mut u8>().read() });
                    free.bytes[class].set(free.bytes[class].get().wrapping_sub((class + 1) * STEP));
                }
                block
            });
            match kept {
                Ok(block) if !block.is_null() => block,
                _ => unsafe { System.alloc(layout(class)) },
            }
        }

        #[inline]
        unsafe fn alloc_zeroed(&self, wanted: Layout) -> *mut u8 {
            // The system knows pages that are zero already.
            if class(wanted).is_none() {
                return unsafe { System.alloc_zeroed(wanted) };
            }
            let block = unsafe { self.alloc(wanted) };
            if !block.is_null() {
                unsafe { block.write_bytes(0, wanted.size()) };
            }
            block
        }

        #[inline]
        unsafe fn dealloc(&self, block: *mut u8, held: Layout) {
            let Some(class) = class(held) else { return unsafe { System.dealloc(block, held) } };
            let kept = FREE.try_with(|free| {
                let bytes = free.bytes[class].get() + (class + 1) * STEP;
                if bytes > KEPT {
                    return false;
                }
                unsafe { block.cast::<*mut u8>().write(free.first[class].get()) };
                free.first[class].set(block);
                free.bytes[class].set(bytes);
                true
            });
            if kept != Ok(true) {
                unsafe { System.dealloc(block, layout(class)) };
            }
        }

        #[inline]
        unsafe fn realloc(&self, block: *mut u8, held: Layout, size: usize) -> *mut u8 {
            // Safety: the caller of realloc promises a size that is valid with this alignment.
            let wanted = unsafe { Layout::from_size_align_unchecked(size, held.align()) };
            match (class(held), class(wanted)) {
                (None, None) => unsafe { System.realloc(block, held, size) },
                (old, new) if old == new => block,
                _ => unsafe {
                    let made = self.alloc(wanted);
                    if !made.is_null() {
                        made.copy_from_nonoverlapping(block, held.size().min(size));
                        self.dealloc(block, held);
                    }
                    made
                },
            }
        }
    }
}

#[global_allocator]
static RJC_SMALL_BLOCKS: rjc_small_blocks::SmallBlocks = rjc_small_blocks::SmallBlocks;
