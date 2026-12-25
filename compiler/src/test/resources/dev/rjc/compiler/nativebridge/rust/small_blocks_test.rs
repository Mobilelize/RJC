// Rust tests of small_blocks.rs: RustSourcesTest compiles them with rustc --test after it, so that the test program itself
// runs on this allocator.

#[cfg(test)]
mod tests {
    use std::alloc::{alloc, alloc_zeroed, dealloc, realloc, Layout};

    struct Held(*mut u8, Layout, u8);
    unsafe impl Send for Held {}

    impl Held {
        fn new(size: usize, align: usize, mark: u8, zeroed: bool) -> Held {
            let layout = Layout::from_size_align(size, align).unwrap();
            let block = unsafe { if zeroed { alloc_zeroed(layout) } else { alloc(layout) } };
            assert!(!block.is_null() && block as usize % align == 0);
            if zeroed {
                assert!(unsafe { std::slice::from_raw_parts(block, size) }.iter().all(|&byte| byte == 0));
            }
            unsafe { block.write_bytes(mark, size) };
            Held(block, layout, mark)
        }

        fn check(&self, size: usize) {
            assert!(unsafe { std::slice::from_raw_parts(self.0, size) }.iter().all(|&byte| byte == self.2));
        }

        fn resize(&mut self, size: usize) {
            let block = unsafe { realloc(self.0, self.1, size) };
            assert!(!block.is_null() && block as usize % self.1.align() == 0);
            self.0 = block;
            self.check(size.min(self.1.size()));
            self.1 = Layout::from_size_align(size, self.1.align()).unwrap();
            unsafe { block.write_bytes(self.2, size) };
        }
    }

    impl Drop for Held {
        fn drop(&mut self) {
            self.check(self.1.size());
            unsafe { dealloc(self.0, self.1) };
        }
    }

    fn step(seed: &mut u64) -> usize {
        *seed ^= *seed << 13;
        *seed ^= *seed >> 7;
        *seed ^= *seed << 17;
        (*seed >> 8) as usize
    }

    fn work(mut seed: u64, steps: usize) -> Vec<Held> {
        let mut all: Vec<Held> = Vec::new();
        for _ in 0..steps {
            let size = 1 + step(&mut seed) % if step(&mut seed) % 8 == 0 { 3000 } else { 560 };
            match step(&mut seed) % 5 {
                0 | 1 => {
                    let align = 1 << (step(&mut seed) % 7);
                    all.push(Held::new(size, align, step(&mut seed) as u8, step(&mut seed) % 3 == 0));
                }
                2 if !all.is_empty() => {
                    let index = step(&mut seed) % all.len();
                    all[index].resize(size);
                }
                _ if !all.is_empty() => drop(all.swap_remove(step(&mut seed) % all.len())),
                _ => {}
            }
        }
        all
    }

    /// Every block keeps its own bytes, so no two live blocks overlap, also when another thread ends them.
    #[test]
    fn blocks_do_not_overlap_and_may_end_in_another_thread() {
        for round in 0..20 {
            let threads: Vec<_> = (0..4).map(|t| std::thread::spawn(move || work(round * 4 + t + 1, 20_000))).collect();
            let left: Vec<Held> = threads.into_iter().flat_map(|thread| thread.join().unwrap()).collect();
            std::thread::spawn(move || drop(left)).join().unwrap();
        }
    }

    /// A value of a thread that ends after the lists of the thread: its memory goes to the system.
    #[test]
    fn a_thread_local_may_allocate_and_free_at_the_end_of_its_thread() {
        struct Late(Vec<Box<u64>>);
        impl Drop for Late {
            fn drop(&mut self) {
                self.0.push(Box::new(2));
                assert_eq!(self.0.drain(..).map(|value| *value).sum::<u64>(), 3);
            }
        }
        thread_local! { static LATE: std::cell::RefCell<Late> = const { std::cell::RefCell::new(Late(Vec::new())) }; }
        for _ in 0..200 {
            std::thread::spawn(|| LATE.with(|late| late.borrow_mut().0.push(Box::new(1)))).join().unwrap();
        }
    }

    /// 3,000 threads one after another, each of which kept about 256 KiB: 750 MiB if they did not give it back.
    #[cfg(windows)]
    #[test]
    fn a_thread_gives_back_what_it_kept() {
        #[repr(C)]
        #[derive(Default)]
        struct Counters { size: u32, faults: u32, numbers: [usize; 8] }
        #[link(name = "kernel32")]
        extern "system" {
            fn GetCurrentProcess() -> isize;
            fn K32GetProcessMemoryInfo(process: isize, counters: *mut Counters, size: u32) -> i32;
        }
        fn committed() -> usize {
            let size = std::mem::size_of::<Counters>() as u32;
            let mut counters = Counters { size, ..Counters::default() };
            assert_ne!(unsafe { K32GetProcessMemoryInfo(GetCurrentProcess(), &mut counters, size) }, 0);
            counters.numbers[6]
        }
        let round = || {
            std::thread::spawn(|| {
                let all: Vec<Vec<u8>> = (0..32).flat_map(|class| (0..8192 / ((class + 1) * 16)).map(move |_| vec![1; (class + 1) * 16])).collect();
                drop(all);
            })
            .join()
            .unwrap()
        };
        (0..50).for_each(|_| round());
        let before = committed();
        (0..3000).for_each(|_| round());
        assert!(committed() < before + (64 << 20), "{before} {}", committed());
    }
}
