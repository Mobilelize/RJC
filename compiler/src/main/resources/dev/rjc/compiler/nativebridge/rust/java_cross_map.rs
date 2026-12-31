/** The value of a set, which has none. */
impl RjcCross for () {
    fn cross_put(&self, _: &mut Vec<i8>) {}
    fn cross_take(_: &mut &[i8]) -> Self {}
}

impl<K: RjcElement + RjcCross, V: RjcElement + RjcCross> RjcCross for RjcMap<K, V> {
    fn cross_put(&self, out: &mut Vec<i8>) {
        let (kind, table) = match &self.form {
            RjcForm::Hash(table) if table.links.is_some() => (1_i8, 0),
            RjcForm::Hash(table) => (0, table.heads.len()),
            RjcForm::Tree(tree) => (if tree.order.is_none() { 2 } else { 3 }, 0),
        };
        kind.cross_put(out);
        self.fixed.cross_put(out);
        (table as i32).cross_put(out);
        self.size().cross_put(out);
        for place in self.places() {
            let pair = self.pair(place);
            pair.0.cross_put(out);
            pair.1.cross_put(out);
        }
    }
    fn cross_take(input: &mut &[i8]) -> Self {
        let (kind, fixed) = (i8::cross_take(input), bool::cross_take(input));
        i32::cross_take(input);
        let pairs: Vec<(K, V)> = (0..__rjc_cross_count(input)).map(|_| (K::cross_take(input), V::cross_take(input))).collect();
        let mut map = match kind {
            0 => {
                // The order of a HashMap depends on the size of its table, which Java does not tell: the smallest table that gives the order that Java saw.
                let hashes: Vec<u32> = pairs.iter().map(|pair| RjcTable::<K, V>::hash(&pair.0)).collect();
                let mut size = ((pairs.len() as f64 / 0.75).ceil() as usize).next_power_of_two().max(16);
                while size < 1 << 26 && hashes.windows(2).any(|two| two[0] as usize & (size - 1) > two[1] as usize & (size - 1)) {
                    size *= 2;
                }
                RjcMap::hash_sized(size as i32).unwrap_or_else(|_| RjcMap::hash())
            }
            1 => RjcMap::linked(),
            _ => RjcMap::tree(),
        };
        for (key, value) in pairs {
            // It has room, as Java had it.
            let _ = map.store(key, value);
        }
        map.changes = 0;
        map.fixed = fixed;
        map
    }
}
