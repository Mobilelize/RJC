/** What stands after a key: a set has nothing there. */
trait RjcAfterKey {
    fn say(&self, text: &mut String);
    const OPEN: char = '{';
    const CLOSE: char = '}';
}

impl<V: RjcJoined> RjcAfterKey for V {
    fn say(&self, text: &mut String) {
        text.push('=');
        self.join(text);
    }
}

impl RjcAfterKey for () {
    fn say(&self, _: &mut String) {}
    const OPEN: char = '[';
    const CLOSE: char = ']';
}

impl<K: RjcElement + RjcJoined, V: RjcElement + RjcAfterKey> RjcJoined for &RjcMap<K, V> {
    fn most(&self) -> usize {
        2 + 6 * self.size() as usize
    }
    fn join(&self, text: &mut String) {
        text.push(V::OPEN);
        for (index, place) in self.places().enumerate() {
            let (key, value) = self.pair(place);
            if index > 0 {
                text.push_str(", ");
            }
            key.join(text);
            value.say(text);
        }
        text.push(V::CLOSE);
    }
}

impl<K: RjcElement + RjcJoined, V: RjcElement + RjcJoined> RjcJoined for RjcEntry<K, V> {
    fn most(&self) -> usize {
        8
    }
    fn join(&self, text: &mut String) {
        self.key.join(text);
        text.push('=');
        self.value.join(text);
    }
}
