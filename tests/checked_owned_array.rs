mod generated {
    include!(env!("RJC_GENERATED_RUST"));
}

use generated::{
    JavaFault, RjcResult, __rjc_borrowedWindow_owned_array, __rjc_compoundStoreFault_owned_array,
    __rjc_simpleStoreFault_owned_array, __rjc_updateArray_owned_array, __rjc_updateBetweenBorrows_owned_array,
};

const OK: i64 = 0;
const DIVIDE_BY_ZERO: i64 = 1;
const INDEX_OUT_OF_BOUNDS: i64 = 2;
const NEGATIVE_ARRAY_SIZE: i64 = 3;

fn ok(value: i64) -> RjcResult {
    RjcResult { value, status: OK }
}

fn index_fault(index: i32, length: i32) -> RjcResult {
    RjcResult { value: (i64::from(length as u32) << 32) | i64::from(index as u32), status: INDEX_OUT_OF_BOUNDS }
}

#[test]
fn computes_with_owned_storage() {
    assert_eq!(__rjc_updateArray_owned_array(1), ok(2));
    assert_eq!(__rjc_updateArray_owned_array(7), ok(22));
    assert_eq!(__rjc_updateArray_owned_array(300), ok(i64::from((1 + 299 * 300 / 2) as i16)));
    assert_eq!(__rjc_updateBetweenBorrows_owned_array(1), ok(11));
    assert_eq!(__rjc_updateBetweenBorrows_owned_array(4), ok(12));
    assert_eq!(__rjc_borrowedWindow_owned_array(5), ok(35));
}

#[test]
fn array_faults_carry_their_kind_and_operands() {
    // A negative length is a Java fault with the length as its operand. The kernel never asks the JVM to retry.
    assert_eq!(__rjc_updateArray_owned_array(-1), RjcResult { value: -1, status: NEGATIVE_ARRAY_SIZE });
    assert_eq!(__rjc_updateArray_owned_array(i32::MIN), RjcResult { value: i64::from(i32::MIN), status: NEGATIVE_ARRAY_SIZE });
    // values[(char) 0]++ on an empty array.
    assert_eq!(__rjc_updateArray_owned_array(0), index_fault(0, 0));
    // A simple store evaluates its value first, so the division fault wins over the bad index.
    assert_eq!(__rjc_simpleStoreFault_owned_array(5), RjcResult { value: 0, status: DIVIDE_BY_ZERO });
    // A compound store checks the element first.
    assert_eq!(__rjc_compoundStoreFault_owned_array(5), index_fault(5, 5));
    assert_eq!(__rjc_borrowedWindow_owned_array(0), index_fault(-1, 0));
    assert_eq!(__rjc_updateArray_owned_array(7), ok(22));
    // The encoding keeps a negative index and the length apart.
    assert_eq!(index_fault(-1, 0).value, 0xffff_ffff);
    let _ = JavaFault::DivideByZero;
}
