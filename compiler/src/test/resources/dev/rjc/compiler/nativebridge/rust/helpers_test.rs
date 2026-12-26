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
        assert_eq!(__rjc_guard(|| -> Result<i32, JavaFault> { panic!("no") }), Err(JavaFault::Thrown(RJC_KIND_PANIC, true)));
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
    fn a_throw_keeps_its_message_until_it_is_read() {
        let thrown = __rjc_thrown(3, Some(&[&"n\u{1f600} ", &-7_i32, &0xd83d_u16, &true, &i64::MIN]));
        assert_eq!(thrown, JavaFault::Thrown(3, true));
        let result = RjcResult::fault(thrown);
        let expected: Vec<u16> = "n\u{1f600} -7".encode_utf16().chain([0xd83d]).chain("true-9223372036854775808".encode_utf16()).collect();
        assert_eq!((result.status & 0xff, result.status >> 8 & 0xff, result.status >> 16 & 1), (RJC_STATUS_THROWN, 3, 1));
        assert_eq!(result.status >> 32, expected.len() as i64);
        let read = unsafe { std::slice::from_raw_parts(result.value as *const u16, expected.len()) };
        assert_eq!(read, expected);
        let bare = RjcResult::fault(__rjc_thrown(0, None));
        assert_eq!(bare, RjcResult { value: 0, status: RJC_STATUS_THROWN });
    }

    #[test]
    fn a_piece_is_found_where_std_finds_it() {
        let mut state = 7_u32;
        let mut next = |below: usize| {
            state ^= state << 13;
            state ^= state >> 17;
            state ^= state << 5;
            state as usize % below
        };
        let letters = ['a', 'b', '\u{e9}', '\u{1f600}'];
        for round in 0..60_000 {
            let (length, kinds) = (next(if round % 4 == 0 { 700 } else { 150 }), 1 + next(4));
            let text: String = (0..length).map(|_| letters[next(kinds)]).collect();
            // A part of the text, or letters that may not be in it.
            let piece: String = if next(3) > 0 {
                text.chars().skip(next(length + 1)).take(next(90)).collect()
            } else {
                (0..next(9)).map(|_| letters[next(4)]).collect()
            };
            let from = text.char_indices().map(|(at, _)| at).nth(next(length + 1)).unwrap_or(text.len());
            assert_eq!(__rjc_find(&text, &piece, from), text[from..].find(&piece).map(|at| at + from), "{piece} in {text} from {from}");
        }
        // Every place of the one match, and a text whose every place may be a start: std's search ends it.
        for at in 0..300 {
            let text = format!("{}needle{}", "n".repeat(at), "e".repeat(300 - at));
            assert_eq!(__rjc_find(&text, "needle", 0), Some(at));
        }
        // The same in letters of two bytes: the place where it takes over may be inside a letter.
        let (text, piece) = ("\u{e9}".repeat(5_000), format!("{}b{}", "\u{e9}".repeat(40), "\u{e9}".repeat(40)));
        assert_eq!(__rjc_find(&format!("{text}{piece}"), &piece, 0), Some(10_000));
        let (text, piece) = ("a".repeat(100_000), format!("{}b{}", "a".repeat(500), "a".repeat(500)));
        assert_eq!(__rjc_find(&text, &piece, 0), None);
        assert_eq!(__rjc_find(&format!("{text}{piece}"), &piece, 3), Some(100_000));
    }

    #[test]
    fn a_panic_keeps_the_text_rust_gave_it() {
        let said = || __rjc_last_panic(|text| text.to_string());
        assert_eq!(__rjc_guard::<()>(|| panic!("plain")), Err(JavaFault::Thrown(RJC_KIND_PANIC, true)));
        assert_eq!(said(), "plain");
        assert_eq!(__rjc_guard::<()>(|| panic!("{} \u{1f600}", 7)), Err(JavaFault::Thrown(RJC_KIND_PANIC, true)));
        assert_eq!(said(), "7 \u{1f600}");
        let result = RjcResult::fault(JavaFault::Thrown(RJC_KIND_PANIC, true));
        assert_eq!((result.status >> 32, result.status & 0xff, result.status >> 8 & 0xff), (6, RJC_STATUS_THROWN, i64::from(RJC_KIND_PANIC)));
        assert_eq!(__rjc_guard::<()>(|| std::panic::panic_any(5_i32)), Err(JavaFault::Panic));
        assert_eq!(__rjc_guard::<()>(|| __rjc_raise(Err(JavaFault::DivideByZero))), Err(JavaFault::DivideByZero));
        assert_eq!(__rjc_failed("no"), JavaFault::Thrown(RJC_KIND_ERR, true));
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
