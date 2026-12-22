// Rust tests of the fixed helpers (compiler/src/main/resources/dev/rjc/compiler/nativebridge/rust). RustSourcesTest
// compiles them with rustc --test after the helpers, as the compiler writes them, and runs them.

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn an_element_is_checked_as_java_checks_it() {
        assert_eq!(__rjc_at(vec![7, 8, 9], 2), Ok(9));
        assert_eq!(__rjc_at([1_i64, 2], -1), Err(JavaFault::IndexOutOfBounds(-1, 2)));
        assert_eq!(__rjc_at(Vec::<i32>::new(), 0), Err(JavaFault::IndexOutOfBounds(0, 0)));
        assert_eq!(__rjc_length(vec![0_u8; 5]), 5);
    }

    #[test]
    fn a_new_array_refuses_a_negative_length_before_memory() {
        assert_eq!(__rjc_new_array(-3, 0_i32), Err(JavaFault::NegativeArraySize(-3)));
        assert_eq!(__rjc_new_array(4, 1.5_f64), Ok(vec![1.5; 4]));
        assert_eq!(__rjc_new_array(0, 0_i8), Ok(Vec::new()));
    }

    #[test]
    fn ids_are_found_by_generation() {
        // A slot holds the generation in the high 32 bits and the row plus 1 in the low ones.
        let slots = [(1_i64 << 32) | 3, 0];
        assert_eq!(__rjc_ids_row(&slots, 1_i64 << 32), 2);
        assert_eq!(__rjc_ids_row(&slots, 2_i64 << 32), -1);
        assert_eq!(__rjc_ids_row(&slots, 5), -1);
        assert_eq!(__rjc_ids_key(&[42], 1), Err(JavaFault::IndexOutOfBounds(1, 1)));
    }

    #[test]
    fn a_panic_becomes_a_fault_at_the_guard() {
        // __rjc_catch lets a panic unwind; __rjc_guard of the export stops it (and silences the panic hook).
        assert_eq!(__rjc_catch(|| 5), Ok(5));
        assert_eq!(__rjc_guard(|| -> Result<i32, JavaFault> { panic!("no") }), Err(JavaFault::Panic));
        assert_eq!(__rjc_guard(|| Ok(__rjc_raise::<i32>(Err(JavaFault::DivideByZero)))), Err(JavaFault::DivideByZero));
        assert_eq!(__rjc_guard(|| -> Result<i32, JavaFault> { __rjc_refuse(JavaFault::OutOfMemory(64)) }), Err(JavaFault::OutOfMemory(64)));
        assert_eq!(__rjc_guard(|| Ok(3)), Ok(3));
    }

    #[test]
    fn faults_become_the_statuses_and_values_the_runtime_reads() {
        assert_eq!(RjcResult::ok(-9), RjcResult { value: -9, status: RJC_STATUS_OK });
        let index = RjcResult::fault(JavaFault::IndexOutOfBounds(-1, 7));
        assert_eq!((index.value as i32, (index.value >> 32) as i32, index.status), (-1, 7, RJC_STATUS_INDEX_OUT_OF_BOUNDS));
        let wide = RjcResult::fault(JavaFault::StringIndexOutOfBounds(5, 2, true));
        assert_eq!((wide.value as i32, ((wide.value as u64 >> 32) as i32) & i32::MAX, wide.value < 0), (5, 2, true));
        let range = RjcResult::fault(JavaFault::StringRangeOutOfBounds(3, -2, 4, true));
        assert_eq!((range.value as i32, (range.value >> 32) as i32), (3, -2));
        assert_eq!((range.status & 0xff, range.status & 0x100 != 0, range.status >> 32), (RJC_STATUS_STRING_RANGE_OUT_OF_BOUNDS, true, 4));
        assert_eq!(RjcResult::fault(JavaFault::Panic).status, RJC_STATUS_PANIC);
    }

    #[test]
    fn a_text_waits_until_it_is_taken() {
        assert_eq!(__rjc_text_put(String::from("héllo")), 6);
        let mut bytes = [0_u8; 6];
        assert_eq!(unsafe { rjc_text_take(bytes.as_mut_ptr(), 6) }, 6);
        assert_eq!(&bytes, "héllo".as_bytes());
        // Taken: nothing waits any more.
        assert_eq!(unsafe { rjc_text_take(bytes.as_mut_ptr(), 6) }, 0);
        assert_eq!(__rjc_array_put(vec![1_i32, -1]), 2);
        let mut ints = [0_u8; 8];
        assert_eq!(unsafe { rjc_text_take(ints.as_mut_ptr(), 8) }, 8);
        assert_eq!(ints, [1_i32.to_ne_bytes(), (-1_i32).to_ne_bytes()].concat()[..]);
    }

    #[test]
    fn a_take_copies_no_more_than_it_is_given() {
        __rjc_text_put(String::from("abcdef"));
        let mut bytes = [0_u8; 3];
        assert_eq!(unsafe { rjc_text_take(bytes.as_mut_ptr(), 3) }, 3);
        assert_eq!(&bytes, b"abc");
        assert_eq!(unsafe { rjc_text_take(bytes.as_mut_ptr(), -1) }, 0);
    }

    #[test]
    fn views_keep_the_bits() {
        let values = [-1_i32, 2];
        assert_eq!(__rjc_view::<i32, u32>(&values), &[u32::MAX, 2]);
        let mut bytes = [-1_i8, 0];
        __rjc_view_mut::<i8, u8>(&mut bytes)[1] = 200;
        assert_eq!(bytes, [-1, -56]);
    }

    #[test]
    fn arrays_of_references_check_the_index() {
        let (mut a, mut b) = (1, 2);
        let mut both = [&mut a, &mut b];
        *__rjc_array_place(&mut both, 1).unwrap() += 10;
        assert_eq!(__rjc_array_place(&mut both, 2).err(), Some(JavaFault::IndexOutOfBounds(2, 2)));
        assert_eq!(__rjc_array_check(&[0; 3], -1), Err(JavaFault::IndexOutOfBounds(-1, 3)));
        assert_eq!(__rjc_array_length(&[0; 3]), 3);
        assert_eq!(b, 12);
    }

    #[test]
    fn a_format_count_has_rusts_limits() {
        assert_eq!(__rjc_count(&65535_i32), 65535);
        assert_eq!(__rjc_count(&&7_i8), 7);
        for wrong in [-1_i64, 65536] {
            let previous = std::panic::take_hook();
            std::panic::set_hook(Box::new(|_| {}));
            let refused = std::panic::catch_unwind(|| __rjc_count(&wrong));
            std::panic::set_hook(previous);
            assert!(refused.is_err());
        }
    }

    #[test]
    fn clearing_the_upper_halves_is_harmless() {
        __rjc_clear_upper();
    }
}

#[test]
#[should_panic(expected = "@SameLength(a, b): 3 and 4 elements")]
fn different_lengths_panic_where_the_method_starts() {
    __rjc_same_length("a, b", 3, 4);
}
