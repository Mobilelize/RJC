mod generated {
    include!(env!("RJC_GENERATED_RUST"));
}

use generated::{
    __rjc_borrowedWindow_owned_array, __rjc_compoundStoreFault_owned_array, __rjc_simpleStoreFault_owned_array,
    __rjc_updateArray_owned_array, __rjc_updateBetweenBorrows_owned_array,
};

const RETRY_ON_JVM: i64 = (1 << 32) + 1;

#[test]
fn computes_with_owned_storage_without_jvm_retry() {
    assert_eq!(__rjc_updateArray_owned_array(1), 2);
    assert_eq!(__rjc_updateArray_owned_array(7), 22);
    assert_eq!(__rjc_updateArray_owned_array(300), i64::from((1 + 299 * 300 / 2) as i16));
    assert_eq!(__rjc_updateBetweenBorrows_owned_array(1), 11);
    assert_eq!(__rjc_updateBetweenBorrows_owned_array(4), 12);
    assert_eq!(__rjc_borrowedWindow_owned_array(5), 35);
}

#[test]
fn array_faults_return_through_the_abi() {
    for size in [-1, 0, i32::MAX] {
        assert_eq!(__rjc_updateArray_owned_array(size), RETRY_ON_JVM);
    }
    assert_eq!(__rjc_simpleStoreFault_owned_array(5), RETRY_ON_JVM);
    assert_eq!(__rjc_compoundStoreFault_owned_array(5), RETRY_ON_JVM);
    assert_eq!(__rjc_borrowedWindow_owned_array(0), RETRY_ON_JVM);
    assert_eq!(__rjc_updateArray_owned_array(7), 22);
}
