mod generated {
    include!(env!("RJC_GENERATED_RUST"));
}

fn handwritten(size: i32) -> i32 {
    let count = usize::try_from(size).unwrap();
    let mut values = Vec::new();
    values.try_reserve_exact(count).expect("benchmark allocation failed");
    values.extend((0..size).map(|index| index.wrapping_mul(2)));
    values.iter().copied().fold(0_i32, i32::wrapping_add)
}

fn batch(size: i32, iterations: i32, process: impl Fn(i32) -> i32) -> i64 {
    let mut checksum = 0_i64;
    for i in 0..iterations {
        checksum += i64::from(process(std::hint::black_box(size + (i & 3))));
    }
    checksum
}

fn run(size: i32, iterations: i32, process: impl Fn(i32) -> i32) {
    for _ in 0..5 {
        std::hint::black_box(batch(size, iterations, &process));
    }
    for _ in 0..7 {
        let start = std::time::Instant::now();
        let checksum = batch(size, iterations, &process);
        let elapsed = start.elapsed().as_nanos() as f64 / f64::from(iterations);
        println!("checksum={checksum} ns/op={elapsed:.3}");
    }
}

fn main() {
    let mut args = std::env::args().skip(1);
    let variant = args.next().expect("expected generated or handwritten");
    let size = args.next().expect("expected an array length").parse().unwrap();
    let iterations = args.next().expect("expected an iteration count").parse().unwrap();
    match variant.as_str() {
        "generated" => run(size, iterations, |size| {
            i32::try_from(generated::__rjc_calculate_owned_array(size)).expect("native array retry")
        }),
        "handwritten" => run(size, iterations, handwritten),
        _ => panic!("unknown benchmark variant"),
    }
}

#[cfg(test)]
mod tests {
    use super::generated::{__rjc_calculate_owned_array, __rjc_zeroed_owned_array};
    use std::alloc::{GlobalAlloc, Layout, System};
    use std::cell::Cell;

    const SIZE: i32 = 137;
    const RETRY: i64 = (1_i64 << 32) + 1;

    #[derive(Clone, Copy)]
    struct Probe {
        fail: bool,
        allocations: usize,
        releases: usize,
    }

    thread_local! {
        static PROBE: Cell<Option<Probe>> = const { Cell::new(None) };
    }

    struct Allocator;

    #[global_allocator]
    static ALLOCATOR: Allocator = Allocator;

    // The probe observes one layout on the test thread and delegates all other
    // allocation and release to System with its original pointer and layout.
    unsafe impl GlobalAlloc for Allocator {
        unsafe fn alloc(&self, layout: Layout) -> *mut u8 {
            let reject = layout.size() == SIZE as usize * size_of::<i32>()
                && PROBE.try_with(|state| {
                    if let Some(mut probe) = state.get() {
                        probe.allocations += 1;
                        state.set(Some(probe));
                        return probe.fail;
                    }
                    false
                }).unwrap_or(false);
            if reject { std::ptr::null_mut() } else { unsafe { System.alloc(layout) } }
        }

        unsafe fn dealloc(&self, data: *mut u8, layout: Layout) {
            if layout.size() == SIZE as usize * size_of::<i32>() {
                let _ = PROBE.try_with(|state| {
                    if let Some(mut probe) = state.get() {
                        probe.releases += 1;
                        state.set(Some(probe));
                    }
                });
            }
            unsafe { System.dealloc(data, layout) }
        }
    }

    #[test]
    fn handles_rejected_reservation_and_releases_successful_storage() {
        for fail in [true, false] {
            PROBE.set(Some(Probe { fail, allocations: 0, releases: 0 }));
            let result = __rjc_calculate_owned_array(std::hint::black_box(SIZE));
            let probe = PROBE.take().unwrap();
            assert_eq!(probe.allocations, 1);
            assert_eq!(probe.releases, usize::from(!fail));
            assert_eq!(result, if fail { RETRY } else { i64::from(SIZE * (SIZE - 1)) });
        }
    }

    #[test]
    fn checks_size_before_allocating_and_zeroes_unwritten_elements() {
        assert_eq!(__rjc_calculate_owned_array(-1), RETRY);
        assert_eq!(__rjc_calculate_owned_array(i32::MAX), RETRY);
        assert_eq!(__rjc_zeroed_owned_array(SIZE), 0);
    }
}
