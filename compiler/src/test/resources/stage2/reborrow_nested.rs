fn main() {
    let mut value = 0;
    let parent = &mut value;
    {
        let child = &mut *parent;
        *child = 17;
    }
    assert_eq!(*parent, 17);
}
