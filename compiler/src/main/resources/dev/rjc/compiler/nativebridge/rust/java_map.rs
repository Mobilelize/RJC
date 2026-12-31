//! java.util.HashMap, LinkedHashMap and TreeMap, and the sets over them, with Java's rules: the same results, the same
//! exceptions, and for a HashMap the order in which OpenJDK's goes over its table. JavaCollections names the Java method of
//! each function. A set is a map without values. Appended when native code uses a map or a set.
//!
//! One difference in the order: OpenJDK makes a tree of eight or more keys that meet in one place of a large table, and its
//! root moves to the front. Here they stay in the order in which they came. Java promises no order of a HashMap.

/** A set has no values: this one is of no size. */
impl RjcElement for () {
    fn same(&self, _: &Self) -> bool {
        true
    }
    fn hash_code(&self) -> i32 {
        0
    }
    const TWICE: &'static str = "duplicate element: ";
}

#[derive(Clone)]
struct RjcNode<K, V> {
    hash: u32,
    /** The next node of the same place in the table, or -1; of a free node the next free one. */
    next: i32,
    /** None in a free node. */
    pair: Option<(K, V)>,
}

/** A HashMap: the table and its growth as in OpenJDK, whose order programs see. The nodes are in one array, not one object each. */
#[derive(Clone)]
struct RjcTable<K, V> {
    heads: Vec<i32>,
    nodes: Vec<RjcNode<K, V>>,
    free: i32,
    size: i32,
    limit: i32,
    load: f32,
    /** Of a LinkedHashMap: for each node the one before and the one after it, and the first and last of all. */
    links: Option<Vec<(i32, i32)>>,
    ends: (i32, i32),
}

const RJC_TABLE: usize = 1 << 30;

#[allow(dead_code)]
impl<K: RjcElement, V: RjcElement> RjcTable<K, V> {
    fn new(linked: bool) -> Self {
        RjcTable {
            heads: Vec::new(),
            nodes: Vec::new(),
            free: -1,
            size: 0,
            limit: 0,
            load: 0.75,
            links: if linked { Some(Vec::new()) } else { None },
            ends: (-1, -1),
        }
    }

    fn hash(key: &K) -> u32 {
        let hash = key.hash_code() as u32;
        hash ^ (hash >> 16)
    }

    #[inline]
    fn find(&self, key: &K) -> i32 {
        if self.heads.is_empty() {
            return -1;
        }
        let hash = Self::hash(key);
        let mut at = self.heads[hash as usize & (self.heads.len() - 1)];
        while at >= 0 {
            let node = &self.nodes[at as usize];
            if node.hash == hash && node.pair.as_ref().is_some_and(|pair| pair.0.same(key)) {
                break;
            }
            at = node.next;
        }
        at
    }

    /** The first table, or one of twice the size. The nodes of a place keep their order in the two places they go to. */
    #[cold]
    #[inline(never)]
    fn grow(&mut self) -> Result<(), JavaFault> {
        let old = self.heads.len();
        if old >= RJC_TABLE {
            self.limit = i32::MAX;
            return Ok(());
        }
        let new = if old > 0 {
            old * 2
        } else if self.limit > 0 {
            self.limit as usize
        } else {
            16
        };
        self.limit = if old >= 16 && new < RJC_TABLE {
            self.limit.wrapping_shl(1)
        } else {
            let limit = new as f32 * self.load;
            if new < RJC_TABLE && limit < RJC_TABLE as f32 {
                limit as i32
            } else {
                i32::MAX
            }
        };
        if self.heads.try_reserve_exact(new - old).is_err() {
            return Err(JavaFault::OutOfMemory(new as i64 * 4));
        }
        self.heads.resize(new, -1);
        for place in 0..old {
            let mut at = std::mem::replace(&mut self.heads[place], -1);
            let mut last = [-1_i32; 2];
            while at >= 0 {
                let next = self.nodes[at as usize].next;
                let upper = self.nodes[at as usize].hash as usize & old != 0;
                match last[upper as usize] {
                    -1 => self.heads[if upper { place + old } else { place }] = at,
                    before => self.nodes[before as usize].next = at,
                }
                self.nodes[at as usize].next = -1;
                last[upper as usize] = at;
                at = next;
            }
        }
        Ok(())
    }

    /** A new node, at the start of its place in the table or at the end. The caller grows the table. */
    fn insert(&mut self, key: K, value: V, first: bool) -> Result<i32, JavaFault> {
        if self.heads.is_empty() {
            self.grow()?;
        }
        let hash = Self::hash(&key);
        let at = if self.free >= 0 {
            let at = self.free;
            self.free = self.nodes[at as usize].next;
            self.nodes[at as usize] = RjcNode { hash, next: -1, pair: Some((key, value)) };
            at
        } else {
            let more = self.nodes.len() == self.nodes.capacity();
            if self.nodes.len() == i32::MAX as usize || more && self.nodes.try_reserve(1).is_err() {
                return Err(JavaFault::OutOfMemory(self.nodes.len() as i64 * std::mem::size_of::<RjcNode<K, V>>() as i64));
            }
            self.nodes.push(RjcNode { hash, next: -1, pair: Some((key, value)) });
            self.nodes.len() as i32 - 1
        };
        self.link(at)?;
        let place = hash as usize & (self.heads.len() - 1);
        let mut found = 0;
        if self.heads[place] < 0 {
            self.heads[place] = at;
        } else {
            let mut last = self.heads[place];
            loop {
                found += 1;
                match self.nodes[last as usize].next {
                    -1 => break,
                    next => last = next,
                }
            }
            if first {
                self.nodes[at as usize].next = self.heads[place];
                self.heads[place] = at;
            } else {
                self.nodes[last as usize].next = at;
            }
        }
        self.size += 1;
        // Many keys in one place of a small table: OpenJDK grows it.
        if found >= (if first { 7 } else { 8 }) && self.heads.len() < 64 {
            self.grow()?;
        }
        Ok(at)
    }

    /** At the end of a LinkedHashMap's order. */
    #[inline]
    fn link(&mut self, at: i32) -> Result<(), JavaFault> {
        let Some(links) = &mut self.links else { return Ok(()) };
        if at as usize == links.len() {
            if links.len() == links.capacity() && links.try_reserve(1).is_err() {
                return Err(JavaFault::OutOfMemory(links.len() as i64 * 8));
            }
            links.push((-1, -1));
        }
        links[at as usize] = (self.ends.1, -1);
        match self.ends.1 {
            -1 => self.ends.0 = at,
            last => links[last as usize].1 = at,
        }
        self.ends.1 = at;
        Ok(())
    }

    fn unlink(&mut self, at: i32) {
        let Some(links) = &mut self.links else { return };
        let (before, after) = links[at as usize];
        match before {
            -1 => self.ends.0 = after,
            before => links[before as usize].1 = after,
        }
        match after {
            -1 => self.ends.1 = before,
            after => links[after as usize].0 = before,
        }
    }

    /** Puts a node that is linked at the front or the end of the order. */
    fn relink(&mut self, at: i32, front: bool) {
        self.unlink(at);
        let Some(links) = &mut self.links else { return };
        if front {
            links[at as usize] = (-1, self.ends.0);
            match self.ends.0 {
                -1 => self.ends.1 = at,
                first => links[first as usize].0 = at,
            }
            self.ends.0 = at;
        } else {
            links[at as usize] = (self.ends.1, -1);
            match self.ends.1 {
                -1 => self.ends.0 = at,
                last => links[last as usize].1 = at,
            }
            self.ends.1 = at;
        }
    }

    fn take(&mut self, at: i32) -> Option<(K, V)> {
        let place = self.nodes[at as usize].hash as usize & (self.heads.len() - 1);
        let next = self.nodes[at as usize].next;
        if self.heads[place] == at {
            self.heads[place] = next;
        } else {
            let mut before = self.heads[place];
            while self.nodes[before as usize].next != at {
                before = self.nodes[before as usize].next;
            }
            self.nodes[before as usize].next = next;
        }
        self.unlink(at);
        self.nodes[at as usize].next = self.free;
        self.free = at;
        self.size -= 1;
        self.nodes[at as usize].pair.take()
    }

    fn clear(&mut self) {
        self.heads.fill(-1);
        self.nodes.clear();
        if let Some(links) = &mut self.links {
            links.clear();
        }
        (self.free, self.size, self.ends) = (-1, 0, (-1, -1));
    }

    fn from(&self, place: usize) -> i32 {
        self.heads[place..].iter().copied().find(|head| *head >= 0).unwrap_or(-1)
    }

    fn first(&self) -> i32 {
        if self.links.is_some() {
            self.ends.0
        } else {
            self.from(0)
        }
    }

    #[inline]
    fn after(&self, at: i32) -> i32 {
        if let Some(links) = &self.links {
            return links[at as usize].1;
        }
        let node = &self.nodes[at as usize];
        if node.next >= 0 {
            node.next
        } else {
            self.from((node.hash as usize & (self.heads.len() - 1)) + 1)
        }
    }

    /** For this many mappings at once, as putAll and the constructor that copies a map do it. */
    fn expect(&mut self, count: i32) -> Result<(), JavaFault> {
        if count == 0 {
            return Ok(());
        }
        if self.heads.is_empty() {
            let wanted = (count as f64 / self.load as f64).ceil();
            let wanted = if wanted < RJC_TABLE as f64 { wanted as i32 } else { RJC_TABLE as i32 };
            if wanted > self.limit {
                self.limit = Self::table(wanted);
            }
        } else {
            while count > self.limit && self.heads.len() < RJC_TABLE {
                self.grow()?;
            }
        }
        Ok(())
    }

    fn table(capacity: i32) -> i32 {
        (capacity.max(1) as u32).next_power_of_two().min(RJC_TABLE as u32) as i32
    }
}

/** A TreeMap: sorted blocks of up to 64 mappings, where a search reads few lines of memory. A place is a block and an index in it. */
#[derive(Clone)]
struct RjcTree<K, V> {
    blocks: Vec<Vec<(K, V)>>,
    size: i32,
    order: RjcOrder<K>,
}

const RJC_BLOCK: usize = 64;

#[allow(dead_code)]
impl<K: RjcElement, V: RjcElement> RjcTree<K, V> {
    fn new(order: RjcOrder<K>) -> Self {
        RjcTree { blocks: Vec::new(), size: 0, order }
    }

    #[inline]
    fn compare(&self, one: &K, two: &K) -> std::cmp::Ordering {
        __rjc_order(&self.order, one, two)
    }

    /** The first place whose key is not less than this one, and whether it is the same. The place may be behind the last of a block. */
    fn seek(&self, key: &K) -> (usize, usize, bool) {
        let (mut low, mut high) = (0, self.blocks.len());
        // The last block whose first key is not greater.
        while low < high {
            let middle = (low + high) / 2;
            match self.compare(&self.blocks[middle][0].0, key) {
                std::cmp::Ordering::Less => low = middle + 1,
                std::cmp::Ordering::Equal => return (middle, 0, true),
                std::cmp::Ordering::Greater => high = middle,
            }
        }
        if low == 0 {
            return (0, 0, false);
        }
        let block = &self.blocks[low - 1];
        match block.binary_search_by(|pair| self.compare(&pair.0, key)) {
            Ok(at) => (low - 1, at, true),
            Err(at) => (low - 1, at, false),
        }
    }

    fn place(&self, block: usize, at: usize) -> i64 {
        if block < self.blocks.len() && at < self.blocks[block].len() {
            (block as i64) << 8 | at as i64
        } else if block + 1 < self.blocks.len() {
            (block as i64 + 1) << 8
        } else {
            -1
        }
    }

    fn insert(&mut self, block: usize, at: usize, key: K, value: V) -> Result<i64, JavaFault> {
        let full = JavaFault::OutOfMemory((RJC_BLOCK * std::mem::size_of::<(K, V)>()) as i64);
        if self.blocks.is_empty() {
            let mut first = Vec::new();
            if self.blocks.try_reserve(1).is_err() || first.try_reserve(4).is_err() {
                return Err(full);
            }
            first.push((key, value));
            self.blocks.push(first);
            self.size += 1;
            return Ok(0);
        }
        let (mut block, mut at) = (block, at);
        if self.blocks[block].len() == RJC_BLOCK {
            let mut upper = Vec::new();
            if self.blocks.try_reserve(1).is_err() || upper.try_reserve_exact(RJC_BLOCK).is_err() {
                return Err(full);
            }
            // Keys that come in their order fill the blocks.
            let half = if at == RJC_BLOCK && block + 1 == self.blocks.len() { RJC_BLOCK - 1 } else { RJC_BLOCK / 2 };
            upper.extend(self.blocks[block].drain(half..));
            self.blocks.insert(block + 1, upper);
            if at > half {
                (block, at) = (block + 1, at - half);
            }
        } else if self.blocks[block].len() == self.blocks[block].capacity() && self.blocks[block].try_reserve(1).is_err() {
            return Err(full);
        }
        self.blocks[block].insert(at, (key, value));
        self.size += 1;
        Ok((block as i64) << 8 | at as i64)
    }

    fn take(&mut self, place: i64) -> Option<(K, V)> {
        let (block, at) = ((place >> 8) as usize, (place & 255) as usize);
        let pair = self.blocks[block].remove(at);
        self.size -= 1;
        if self.blocks[block].is_empty() {
            self.blocks.remove(block);
        } else if self.blocks[block].len() < RJC_BLOCK / 4 && block + 1 < self.blocks.len() && self.blocks[block + 1].len() < RJC_BLOCK / 2
        {
            let next = self.blocks.remove(block + 1);
            self.blocks[block].extend(next);
        }
        Some(pair)
    }

    fn last(&self) -> i64 {
        match self.blocks.last() {
            Some(block) => (self.blocks.len() as i64 - 1) << 8 | (block.len() as i64 - 1),
            None => -1,
        }
    }

    fn before(&self, place: i64) -> i64 {
        if place & 255 > 0 {
            place - 1
        } else if place > 0 {
            let block = (place >> 8) as usize - 1;
            (block as i64) << 8 | (self.blocks[block].len() as i64 - 1)
        } else {
            -1
        }
    }
}

#[derive(Clone)]
enum RjcForm<K, V> {
    Hash(RjcTable<K, V>),
    Tree(RjcTree<K, V>),
}

/** A Java map, and with V = () a Java set. */
#[allow(dead_code)]
#[derive(Clone)]
struct RjcMap<K, V> {
    form: RjcForm<K, V>,
    /** modCount: a loop over the map compares it. */
    changes: i32,
    /** Made by of or copyOf: every change throws. */
    fixed: bool,
}

/** A mapping that a map gave away: firstEntry() and the others give a copy, as in Java. */
#[allow(dead_code)]
#[derive(Clone, Copy)]
struct RjcEntry<K, V> {
    key: K,
    value: V,
}

#[allow(dead_code)]
impl<K: RjcElement, V: RjcElement> RjcEntry<K, V> {
    fn of(key: K, value: V) -> Self {
        RjcEntry { key, value }
    }
    fn whole(&self) -> Self {
        self.clone()
    }
    fn key(&self) -> K {
        self.key.clone()
    }
    fn value(&self) -> V {
        self.value.clone()
    }
    fn same_entry(&self, other: &Self) -> bool {
        self.same(other)
    }
    fn entry_hash(&self) -> i32 {
        self.hash_code()
    }
    fn set_value(&self, _: V) -> Result<V, JavaFault> {
        Err(__rjc_thrown(RJC_UNSUPPORTED, None))
    }
}

impl<K: RjcElement, V: RjcElement> RjcElement for RjcEntry<K, V> {
    fn same(&self, other: &Self) -> bool {
        self.key.same(&other.key) && self.value.same(&other.value)
    }
    fn hash_code(&self) -> i32 {
        self.key.hash_code() ^ self.value.hash_code()
    }
}

/** The mapping where a loop over entrySet() is: read from the map each time, as Java's entry is the map's own node. */
#[allow(dead_code)]
#[derive(Clone, Copy, Default)]
struct RjcAt {
    place: i64,
    changes: i32,
}

#[allow(dead_code)]
impl<K: RjcElement, V: RjcElement> RjcMap<K, V> {
    fn over(form: RjcForm<K, V>) -> Self {
        RjcMap { form, changes: 0, fixed: false }
    }

    fn hash() -> Self {
        Self::over(RjcForm::Hash(RjcTable::new(false)))
    }

    fn linked() -> Self {
        Self::over(RjcForm::Hash(RjcTable::new(true)))
    }

    fn with_table(linked: bool, capacity: i32, load: f32) -> Result<Self, JavaFault> {
        if capacity < 0 {
            return Err(__rjc_thrown(RJC_ILLEGAL_ARGUMENT, Some(&[&"Illegal initial capacity: ", &capacity])));
        }
        if load <= 0.0 || load.is_nan() {
            return Err(__rjc_thrown(RJC_ILLEGAL_ARGUMENT, Some(&[&"Illegal load factor: ", &format!("{load:?}").as_str()])));
        }
        let mut table = RjcTable::new(linked);
        table.load = load;
        table.limit = RjcTable::<K, V>::table(capacity);
        Ok(Self::over(RjcForm::Hash(table)))
    }

    fn hash_sized(capacity: i32) -> Result<Self, JavaFault> {
        Self::with_table(false, capacity, 0.75)
    }

    fn linked_sized(capacity: i32) -> Result<Self, JavaFault> {
        Self::with_table(true, capacity, 0.75)
    }

    fn hash_loaded(capacity: i32, load: f32) -> Result<Self, JavaFault> {
        Self::with_table(false, capacity, load)
    }

    fn linked_loaded(capacity: i32, load: f32) -> Result<Self, JavaFault> {
        Self::with_table(true, capacity, load)
    }

    /** HashMap.newHashMap: room for this many mappings. */
    fn hash_for(count: i32) -> Result<Self, JavaFault> {
        Self::for_count(false, count)
    }

    fn linked_for(count: i32) -> Result<Self, JavaFault> {
        Self::for_count(true, count)
    }

    fn for_count(linked: bool, count: i32) -> Result<Self, JavaFault> {
        if count < 0 {
            return Err(__rjc_thrown(RJC_ILLEGAL_ARGUMENT, Some(&[&"Negative number of mappings: ", &count])));
        }
        Self::with_table(linked, (count as f64 / 0.75).ceil().min(i32::MAX as f64) as i32, 0.75)
    }

    fn tree() -> Self {
        Self::over(RjcForm::Tree(RjcTree::new(None)))
    }

    fn tree_with(order: impl Fn(K, K) -> i32 + Send + Sync + 'static) -> Result<Self, JavaFault> {
        Ok(Self::over(RjcForm::Tree(RjcTree::new(Some(std::sync::Arc::new(order))))))
    }

    fn hash_copy(other: &Self) -> Result<Self, JavaFault> {
        let mut map = Self::hash();
        map.put_all(other)?;
        Ok(map)
    }

    fn linked_copy(other: &Self) -> Result<Self, JavaFault> {
        let mut map = Self::linked();
        map.put_all(other)?;
        Ok(map)
    }

    fn tree_copy(other: &Self) -> Result<Self, JavaFault> {
        let mut map = Self::tree();
        map.put_all(other)?;
        Ok(map)
    }

    /** new TreeMap<>(sorted): with its order. */
    fn tree_like(other: &Self) -> Result<Self, JavaFault> {
        let order = match &other.form {
            RjcForm::Tree(tree) => tree.order.clone(),
            RjcForm::Hash(_) => None,
        };
        let mut map = Self::over(RjcForm::Tree(RjcTree::new(order)));
        map.put_all(other)?;
        Ok(map)
    }

    /** One more mapping of Map.of(k, v, ...). */
    fn with(mut self, key: K, value: V) -> Result<Self, JavaFault> {
        if self.find(&key) >= 0 {
            // The text of a key that is a record has no form here, so this exception has no message then.
            return Err(match key.said() {
                Some(text) => __rjc_thrown(RJC_ILLEGAL_ARGUMENT, Some(&[&V::TWICE, &text.as_str()])),
                None => __rjc_thrown(RJC_ILLEGAL_ARGUMENT, None),
            });
        }
        self.store(key, value)?;
        Ok(self)
    }

    fn fixed(mut self) -> Self {
        self.fixed = true;
        self
    }

    fn copy_of(other: &Self) -> Result<Self, JavaFault> {
        Ok(Self::linked_copy(other)?.fixed())
    }

    #[inline]
    fn writable(&self) -> Result<(), JavaFault> {
        if self.fixed {
            Err(__rjc_thrown(RJC_UNSUPPORTED, None))
        } else {
            Ok(())
        }
    }

    // Places: a node of the table or a place of the tree; -1 is none.

    #[inline]
    fn find(&self, key: &K) -> i64 {
        match &self.form {
            RjcForm::Hash(map) => map.find(key) as i64,
            RjcForm::Tree(map) => match map.seek(key) {
                (block, at, true) => (block as i64) << 8 | at as i64,
                _ => -1,
            },
        }
    }

    #[inline]
    fn start(&self) -> i64 {
        match &self.form {
            RjcForm::Hash(map) => map.first() as i64,
            RjcForm::Tree(map) => map.place(0, 0),
        }
    }

    #[inline]
    fn after(&self, place: i64) -> i64 {
        match &self.form {
            RjcForm::Hash(map) => map.after(place as i32) as i64,
            RjcForm::Tree(map) => map.place((place >> 8) as usize, (place & 255) as usize + 1),
        }
    }

    fn end(&self) -> i64 {
        match &self.form {
            RjcForm::Hash(map) if map.links.is_some() => map.ends.1 as i64,
            RjcForm::Hash(_) => -1,
            RjcForm::Tree(map) => map.last(),
        }
    }

    #[inline]
    fn pair(&self, place: i64) -> &(K, V) {
        match &self.form {
            RjcForm::Hash(map) => map.nodes[place as usize].pair.as_ref().expect("a mapping that is there"),
            RjcForm::Tree(map) => &map.blocks[(place >> 8) as usize][(place & 255) as usize],
        }
    }

    #[inline]
    fn value_mut(&mut self, place: i64) -> &mut V {
        match &mut self.form {
            RjcForm::Hash(map) => &mut map.nodes[place as usize].pair.as_mut().expect("a mapping that is there").1,
            RjcForm::Tree(map) => &mut map.blocks[(place >> 8) as usize][(place & 255) as usize].1,
        }
    }

    fn take(&mut self, place: i64) -> Option<(K, V)> {
        self.changes = self.changes.wrapping_add(1);
        match &mut self.form {
            RjcForm::Hash(map) => map.take(place as i32),
            RjcForm::Tree(map) => map.take(place),
        }
    }

    /** put: the value before, if any. */
    #[inline]
    fn store(&mut self, key: K, value: V) -> Result<Option<V>, JavaFault> {
        let place = match &mut self.form {
            RjcForm::Hash(map) => {
                let at = map.find(&key);
                if at < 0 {
                    map.insert(key, value, false)?;
                    if map.size > map.limit {
                        map.grow()?;
                    }
                    self.changes = self.changes.wrapping_add(1);
                    return Ok(None);
                }
                at as i64
            }
            RjcForm::Tree(map) => {
                let (block, at, found) = map.seek(&key);
                if !found {
                    map.insert(block, at, key, value)?;
                    self.changes = self.changes.wrapping_add(1);
                    return Ok(None);
                }
                (block as i64) << 8 | at as i64
            }
        };
        Ok(Some(std::mem::replace(self.value_mut(place), value)))
    }

    /** computeIfAbsent, compute and merge look at the size before, and put a new node at the start of its place. */
    fn prepare(&mut self) -> Result<(), JavaFault> {
        match &mut self.form {
            RjcForm::Hash(map) if map.size > map.limit || map.heads.is_empty() => map.grow(),
            _ => Ok(()),
        }
    }

    fn store_new(&mut self, key: K, value: V) -> Result<(), JavaFault> {
        self.changes = self.changes.wrapping_add(1);
        match &mut self.form {
            RjcForm::Hash(map) => map.insert(key, value, true).map(|_| ()),
            RjcForm::Tree(map) => {
                let (block, at, _) = map.seek(&key);
                map.insert(block, at, key, value).map(|_| ())
            }
        }
    }

    // The methods of Map.

    #[inline]
    fn size(&self) -> i32 {
        match &self.form {
            RjcForm::Hash(map) => map.size,
            RjcForm::Tree(map) => map.size,
        }
    }

    #[inline]
    fn is_empty(&self) -> bool {
        self.size() == 0
    }

    #[inline]
    fn get(&self, key: K) -> Result<RjcBox<V>, JavaFault> {
        let place = self.find(&key);
        Ok(if place < 0 { None } else { Some(self.pair(place).1.clone()) })
    }

    #[inline]
    fn get_or(&self, key: K, other: V) -> Result<V, JavaFault> {
        let place = self.find(&key);
        Ok(if place < 0 { other } else { self.pair(place).1.clone() })
    }

    #[inline]
    fn has_key(&self, key: K) -> Result<bool, JavaFault> {
        Ok(self.find(&key) >= 0)
    }

    fn has_value(&self, value: V) -> bool {
        self.places().any(|place| self.pair(place).1.same(&value))
    }

    #[inline]
    fn put(&mut self, key: K, value: V) -> Result<RjcBox<V>, JavaFault> {
        self.writable()?;
        self.store(key, value)
    }

    fn put_all(&mut self, other: &Self) -> Result<(), JavaFault> {
        self.writable()?;
        if let RjcForm::Hash(map) = &mut self.form {
            map.expect(other.size())?;
        }
        for place in other.places() {
            let (key, value) = other.pair(place);
            self.store(key.clone(), value.clone())?;
        }
        Ok(())
    }

    fn put_if_absent(&mut self, key: K, value: V) -> Result<RjcBox<V>, JavaFault> {
        self.writable()?;
        let place = self.find(&key);
        if place >= 0 {
            return Ok(Some(self.pair(place).1.clone()));
        }
        self.store(key, value)
    }

    fn remove(&mut self, key: K) -> Result<RjcBox<V>, JavaFault> {
        self.writable()?;
        let place = self.find(&key);
        Ok(if place < 0 { None } else { self.take(place).map(|pair| pair.1) })
    }

    fn remove_pair(&mut self, key: K, value: V) -> Result<bool, JavaFault> {
        self.writable()?;
        let place = self.find(&key);
        let found = place >= 0 && self.pair(place).1.same(&value);
        if found {
            self.take(place);
        }
        Ok(found)
    }

    fn replace(&mut self, key: K, value: V) -> Result<RjcBox<V>, JavaFault> {
        self.writable()?;
        let place = self.find(&key);
        Ok(if place < 0 { None } else { Some(std::mem::replace(self.value_mut(place), value)) })
    }

    fn replace_pair(&mut self, key: K, old: V, new: V) -> Result<bool, JavaFault> {
        self.writable()?;
        let place = self.find(&key);
        let found = place >= 0 && self.pair(place).1.same(&old);
        if found {
            *self.value_mut(place) = new;
        }
        Ok(found)
    }

    fn compute_if_absent(&mut self, key: K, mut make: impl FnMut(K) -> RjcBox<V>) -> Result<RjcBox<V>, JavaFault> {
        self.writable()?;
        self.prepare()?;
        let place = self.find(&key);
        if place >= 0 {
            return Ok(Some(self.pair(place).1.clone()));
        }
        let made = make(key.clone());
        if let Some(value) = &made {
            self.store_new(key, value.clone())?;
        }
        Ok(made)
    }

    fn compute_if_present(&mut self, key: K, mut change: impl FnMut(K, V) -> RjcBox<V>) -> Result<RjcBox<V>, JavaFault> {
        self.writable()?;
        let place = self.find(&key);
        if place < 0 {
            return Ok(None);
        }
        let made = change(key, self.pair(place).1.clone());
        self.set_or_take(place, &made);
        Ok(made)
    }

    fn set_or_take(&mut self, place: i64, value: &RjcBox<V>) {
        match value {
            Some(value) => *self.value_mut(place) = value.clone(),
            None => {
                self.take(place);
            }
        }
    }

    fn compute(&mut self, key: K, mut change: impl FnMut(K, RjcBox<V>) -> RjcBox<V>) -> Result<RjcBox<V>, JavaFault> {
        self.writable()?;
        self.prepare()?;
        let place = self.find(&key);
        let before = if place < 0 { None } else { Some(self.pair(place).1.clone()) };
        let made = change(key.clone(), before);
        if place >= 0 {
            self.set_or_take(place, &made);
        } else if let Some(value) = &made {
            self.store_new(key, value.clone())?;
        }
        Ok(made)
    }

    #[inline]
    fn merge(&mut self, key: K, value: V, mut join: impl FnMut(V, V) -> RjcBox<V>) -> Result<RjcBox<V>, JavaFault> {
        self.writable()?;
        self.prepare()?;
        let place = self.find(&key);
        if place < 0 {
            self.store_new(key, value.clone())?;
            return Ok(Some(value));
        }
        let made = join(self.pair(place).1.clone(), value);
        self.set_or_take(place, &made);
        Ok(made)
    }

    fn clear(&mut self) -> Result<(), JavaFault> {
        self.writable()?;
        self.changes = self.changes.wrapping_add(1);
        match &mut self.form {
            RjcForm::Hash(map) => map.clear(),
            RjcForm::Tree(map) => {
                map.blocks.clear();
                map.size = 0;
            }
        }
        Ok(())
    }

    fn for_each(&self, mut work: impl FnMut(K, V)) -> Result<(), JavaFault> {
        for place in self.places() {
            let (key, value) = self.pair(place);
            work(key.clone(), value.clone());
        }
        Ok(())
    }

    fn replace_all(&mut self, mut change: impl FnMut(K, V) -> V) -> Result<(), JavaFault> {
        self.writable()?;
        let mut place = self.start();
        while place >= 0 {
            let (key, value) = self.pair(place);
            let made = change(key.clone(), value.clone());
            *self.value_mut(place) = made;
            place = self.after(place);
        }
        Ok(())
    }

    fn same_map(&self, other: &Self) -> bool {
        self.size() == other.size()
            && self.places().all(|place| {
                let (key, value) = self.pair(place);
                let there = other.find(key);
                there >= 0 && other.pair(there).1.same(value)
            })
    }

    fn map_hash(&self) -> i32 {
        self.places().fold(0_i32, |hash, place| {
            let (key, value) = self.pair(place);
            hash.wrapping_add(key.hash_code() ^ value.hash_code())
        })
    }

    fn places(&self) -> impl Iterator<Item = i64> + '_ {
        let mut place = self.start();
        std::iter::from_fn(move || {
            let now = place;
            if now < 0 {
                return None;
            }
            place = self.after(now);
            Some(now)
        })
    }

    // keySet(), values() and entrySet(): views of the map, whose methods are called on it.

    fn keys(&self) -> RjcKeys<'_, K, V> {
        RjcKeys(self)
    }

    fn values(&self) -> RjcValues<'_, K, V> {
        RjcValues(self)
    }

    fn holds_all(&self, other: &impl RjcSource<K>) -> Result<bool, JavaFault> {
        let mut all = true;
        other.each(|key| all = all && self.find(key) >= 0);
        Ok(all)
    }

    fn drop_key(&mut self, key: K) -> Result<bool, JavaFault> {
        Ok(self.remove(key)?.is_some())
    }

    fn drop_value(&mut self, value: V) -> Result<bool, JavaFault> {
        self.writable()?;
        let found = self.places().find(|place| self.pair(*place).1.same(&value));
        if let Some(place) = found {
            self.take(place);
        }
        Ok(found.is_some())
    }

    /** Removes what the test finds. The test of a later mapping may throw: those before it are gone then, as in Java. */
    fn drop_if(&mut self, mut test: impl FnMut(&(K, V)) -> bool) -> Result<bool, JavaFault> {
        self.writable()?;
        let mut found = false;
        let mut place = self.start();
        while place >= 0 {
            if test(self.pair(place)) {
                found = true;
                place = self.take_and_go(place);
            } else {
                place = self.after(place);
            }
        }
        Ok(found)
    }

    /** Removes the mapping, and gives the place of the one after it. */
    fn take_and_go(&mut self, place: i64) -> i64 {
        if let RjcForm::Hash(map) = &self.form {
            let next = map.after(place as i32) as i64;
            self.take(place);
            return next;
        }
        self.take(place);
        let RjcForm::Tree(map) = &self.form else { return -1 };
        map.place((place >> 8) as usize, (place & 255) as usize)
    }

    fn drop_keys_if(&mut self, mut test: impl FnMut(K) -> bool) -> Result<bool, JavaFault> {
        self.drop_if(|pair| test(pair.0.clone()))
    }

    fn drop_values_if(&mut self, mut test: impl FnMut(V) -> bool) -> Result<bool, JavaFault> {
        self.drop_if(|pair| test(pair.1.clone()))
    }

    fn drop_keys(&mut self, other: &impl RjcSource<K>) -> Result<bool, JavaFault> {
        self.drop_if(|pair| other.holds(&pair.0))
    }

    fn keep_keys(&mut self, other: &impl RjcSource<K>) -> Result<bool, JavaFault> {
        self.drop_if(|pair| !other.holds(&pair.0))
    }

    fn drop_values(&mut self, other: &impl RjcSource<V>) -> Result<bool, JavaFault> {
        self.drop_if(|pair| other.holds(&pair.1))
    }

    fn keep_values(&mut self, other: &impl RjcSource<V>) -> Result<bool, JavaFault> {
        self.drop_if(|pair| !other.holds(&pair.1))
    }

    fn all_values(&self, other: &impl RjcSource<V>) -> bool {
        let mut all = true;
        other.each(|value| all = all && self.places().any(|place| self.pair(place).1.same(value)));
        all
    }

    fn each_key(&self, mut work: impl FnMut(K)) -> Result<(), JavaFault> {
        self.places().for_each(|place| work(self.pair(place).0.clone()));
        Ok(())
    }

    fn each_value(&self, mut work: impl FnMut(V)) -> Result<(), JavaFault> {
        self.places().for_each(|place| work(self.pair(place).1.clone()));
        Ok(())
    }

    fn keys_hash(&self) -> i32 {
        self.places().fold(0_i32, |hash, place| hash.wrapping_add(self.pair(place).0.hash_code()))
    }

    fn key_cursor(&mut self) -> RjcWalker<'_, K, Self> {
        RjcWalker::new(self, |map, place| map.pair(place).0.clone())
    }

    fn value_cursor(&mut self) -> RjcWalker<'_, V, Self> {
        RjcWalker::new(self, |map, place| map.pair(place).1.clone())
    }

    // A loop over a view: see RjcList::step.

    #[inline]
    fn changes(&self) -> i32 {
        self.changes
    }

    #[inline]
    fn more(&self, place: i64) -> bool {
        place >= 0
    }

    #[inline]
    fn unchanged(&self, changes: i32) -> Result<(), JavaFault> {
        if self.changes != changes {
            Err(__rjc_thrown(RJC_CONCURRENT, None))
        } else {
            Ok(())
        }
    }

    #[inline]
    fn step_key(&self, place: i64, changes: i32) -> Result<K, JavaFault> {
        self.unchanged(changes)?;
        Ok(self.pair(place).0.clone())
    }

    #[inline]
    fn step_value(&self, place: i64, changes: i32) -> Result<V, JavaFault> {
        self.unchanged(changes)?;
        Ok(self.pair(place).1.clone())
    }

    #[inline]
    fn step_entry(&self, place: i64, changes: i32) -> Result<RjcAt, JavaFault> {
        self.unchanged(changes)?;
        Ok(RjcAt { place, changes })
    }

    /** The mapping of a loop. After a change of the map its place may be another's: the compiler refuses to ask then. */
    #[inline]
    fn at(&self, at: RjcAt) -> &(K, V) {
        assert!(
            self.changes == at.changes,
            "a mapping of a loop is read after the loop put or removed a key: read its key and value before that"
        );
        self.pair(at.place)
    }

    #[inline]
    fn key_at(&self, at: RjcAt) -> Result<K, JavaFault> {
        Ok(self.at(at).0.clone())
    }

    #[inline]
    fn value_at(&self, at: RjcAt) -> Result<V, JavaFault> {
        Ok(self.at(at).1.clone())
    }

    fn set_at(&mut self, at: RjcAt, value: V) -> Result<V, JavaFault> {
        self.writable()?;
        self.at(at);
        Ok(std::mem::replace(self.value_mut(at.place), value))
    }

    // SortedMap, NavigableMap and the ends of a LinkedHashMap.

    /** The mapping of a loop as a value. */
    fn entry_at(&self, at: RjcAt) -> Result<RjcEntry<K, V>, JavaFault> {
        let (key, value) = self.at(at);
        Ok(RjcEntry { key: key.clone(), value: value.clone() })
    }

    #[inline]
    fn whole(&self) -> &Self {
        self
    }

    fn entries(&self) -> RjcEntries<'_, K, V> {
        RjcEntries(self)
    }

    fn entry(&self, place: i64) -> RjcBox<RjcEntry<K, V>> {
        if place < 0 {
            return None;
        }
        let (key, value) = self.pair(place);
        Some(RjcEntry { key: key.clone(), value: value.clone() })
    }

    fn key(&self, place: i64) -> RjcBox<K> {
        if place < 0 {
            None
        } else {
            Some(self.pair(place).0.clone())
        }
    }

    fn first_entry(&self) -> RjcBox<RjcEntry<K, V>> {
        self.entry(self.start())
    }

    fn last_entry(&self) -> RjcBox<RjcEntry<K, V>> {
        self.entry(self.end())
    }

    fn first_key(&self) -> Result<K, JavaFault> {
        self.key(self.start()).ok_or_else(|| __rjc_thrown(RJC_NO_ELEMENT, None))
    }

    fn last_key(&self) -> Result<K, JavaFault> {
        self.key(self.end()).ok_or_else(|| __rjc_thrown(RJC_NO_ELEMENT, None))
    }

    fn poll_first_entry(&mut self) -> Result<RjcBox<RjcEntry<K, V>>, JavaFault> {
        let place = self.start();
        Ok(if place < 0 { None } else { self.take(place).map(|(key, value)| RjcEntry { key, value }) })
    }

    fn poll_last_entry(&mut self) -> Result<RjcBox<RjcEntry<K, V>>, JavaFault> {
        let place = self.end();
        Ok(if place < 0 { None } else { self.take(place).map(|(key, value)| RjcEntry { key, value }) })
    }

    /** The nearest mapping below or above a key, or the one of the key itself. */
    fn near(&self, key: &K, above: bool, itself: bool) -> i64 {
        let RjcForm::Tree(map) = &self.form else { return -1 };
        let (block, at, found) = map.seek(key);
        if found && itself {
            return map.place(block, at);
        }
        if above {
            return map.place(block, if found { at + 1 } else { at });
        }
        if at > 0 {
            (block as i64) << 8 | (at as i64 - 1)
        } else {
            map.before((block as i64) << 8)
        }
    }

    fn floor_key(&self, key: K) -> Result<RjcBox<K>, JavaFault> {
        Ok(self.key(self.near(&key, false, true)))
    }
    fn lower_key(&self, key: K) -> Result<RjcBox<K>, JavaFault> {
        Ok(self.key(self.near(&key, false, false)))
    }
    fn ceiling_key(&self, key: K) -> Result<RjcBox<K>, JavaFault> {
        Ok(self.key(self.near(&key, true, true)))
    }
    fn higher_key(&self, key: K) -> Result<RjcBox<K>, JavaFault> {
        Ok(self.key(self.near(&key, true, false)))
    }
    fn floor_entry(&self, key: K) -> Result<RjcBox<RjcEntry<K, V>>, JavaFault> {
        Ok(self.entry(self.near(&key, false, true)))
    }
    fn lower_entry(&self, key: K) -> Result<RjcBox<RjcEntry<K, V>>, JavaFault> {
        Ok(self.entry(self.near(&key, false, false)))
    }
    fn ceiling_entry(&self, key: K) -> Result<RjcBox<RjcEntry<K, V>>, JavaFault> {
        Ok(self.entry(self.near(&key, true, true)))
    }
    fn higher_entry(&self, key: K) -> Result<RjcBox<RjcEntry<K, V>>, JavaFault> {
        Ok(self.entry(self.near(&key, true, false)))
    }

    /** putFirst and putLast: a new key at that end of the order, a known one moved there. A TreeMap has its own order. */
    fn put_end(&mut self, key: K, value: V, front: bool) -> Result<RjcBox<V>, JavaFault> {
        if self.fixed || matches!(self.form, RjcForm::Tree(_)) {
            return Err(__rjc_thrown(RJC_UNSUPPORTED, None));
        }
        let before = self.store(key.clone(), value)?;
        let place = self.find(&key) as i32;
        self.changes = self.changes.wrapping_add(1);
        if let RjcForm::Hash(map) = &mut self.form {
            map.relink(place, front);
        }
        Ok(before)
    }

    fn put_first(&mut self, key: K, value: V) -> Result<RjcBox<V>, JavaFault> {
        self.put_end(key, value, true)
    }

    fn put_last(&mut self, key: K, value: V) -> Result<RjcBox<V>, JavaFault> {
        self.put_end(key, value, false)
    }
}

/** What only a set has. */
#[allow(dead_code)]
impl<K: RjcElement> RjcMap<K, ()> {
    #[inline]
    fn add(&mut self, key: K) -> Result<bool, JavaFault> {
        self.writable()?;
        match &self.form {
            // put keeps the key that is there, and so does this.
            _ if self.find(&key) >= 0 => Ok(false),
            _ => Ok(self.store(key, ())?.is_none()),
        }
    }

    fn add_all(&mut self, other: &impl RjcSource<K>) -> Result<bool, JavaFault> {
        self.writable()?;
        let before = self.size();
        let mut result = Ok(());
        other.each(|key| {
            if result.is_ok() {
                result = self.add(key.clone()).map(|_| ());
            }
        });
        result?;
        Ok(self.size() != before)
    }

    fn with_key(self, key: K) -> Result<Self, JavaFault> {
        self.with(key, ())
    }

    /** With room for all elements, as JDK 25 makes it; before, 12, 24, 48, ... elements got a table of twice the size. */
    fn set_table(linked: bool, other: &impl RjcSource<K>) -> Result<Self, JavaFault> {
        let mut set = Self::for_count(linked, other.count().max(12) as i32)?;
        set.add_all(other)?;
        Ok(set)
    }

    fn hash_set(other: &impl RjcSource<K>) -> Result<Self, JavaFault> {
        Self::set_table(false, other)
    }

    fn linked_set(other: &impl RjcSource<K>) -> Result<Self, JavaFault> {
        Self::set_table(true, other)
    }

    fn tree_set(other: &impl RjcSource<K>) -> Result<Self, JavaFault> {
        let mut set = Self::tree();
        set.add_all(other)?;
        Ok(set)
    }

    fn set_copy_of(other: &impl RjcSource<K>) -> Result<Self, JavaFault> {
        Ok(Self::linked_set(other)?.fixed())
    }

    fn poll_first(&mut self) -> Result<RjcBox<K>, JavaFault> {
        let place = self.start();
        Ok(if place < 0 { None } else { self.take(place).map(|pair| pair.0) })
    }

    fn poll_last(&mut self) -> Result<RjcBox<K>, JavaFault> {
        let place = self.end();
        Ok(if place < 0 { None } else { self.take(place).map(|pair| pair.0) })
    }

    fn remove_first(&mut self) -> Result<K, JavaFault> {
        self.poll_first()?.ok_or_else(|| __rjc_thrown(RJC_NO_ELEMENT, None))
    }

    fn remove_last(&mut self) -> Result<K, JavaFault> {
        self.poll_last()?.ok_or_else(|| __rjc_thrown(RJC_NO_ELEMENT, None))
    }

    fn add_first(&mut self, key: K) -> Result<(), JavaFault> {
        self.put_end(key, (), true).map(|_| ())
    }

    fn add_last(&mut self, key: K) -> Result<(), JavaFault> {
        self.put_end(key, (), false).map(|_| ())
    }
}

impl<K: RjcElement> RjcSource<K> for RjcMap<K, ()> {
    fn count(&self) -> usize {
        self.size() as usize
    }
    fn each(&self, mut work: impl FnMut(&K)) {
        self.places().for_each(|place| work(&self.pair(place).0));
    }
    fn holds(&self, item: &K) -> bool {
        self.find(item) >= 0
    }
    fn sorting(&self) -> Option<RjcOrder<K>> {
        match &self.form {
            RjcForm::Tree(map) => Some(map.order.clone()),
            RjcForm::Hash(_) => None,
        }
    }
}

/** keySet() where a function takes a collection. */
#[allow(dead_code)]
struct RjcKeys<'a, K, V>(&'a RjcMap<K, V>);

impl<K: RjcElement, V: RjcElement> RjcSource<K> for RjcKeys<'_, K, V> {
    fn count(&self) -> usize {
        self.0.size() as usize
    }
    fn each(&self, mut work: impl FnMut(&K)) {
        self.0.places().for_each(|place| work(&self.0.pair(place).0));
    }
    fn holds(&self, item: &K) -> bool {
        self.0.find(item) >= 0
    }
}

/** values() where a function takes a collection. */
#[allow(dead_code)]
struct RjcEntries<'a, K, V>(&'a RjcMap<K, V>);

impl<K: RjcElement, V: RjcElement> RjcSource<RjcEntry<K, V>> for RjcEntries<'_, K, V> {
    fn count(&self) -> usize {
        self.0.size() as usize
    }
    fn each(&self, mut work: impl FnMut(&RjcEntry<K, V>)) {
        for place in self.0.places() {
            let (key, value) = self.0.pair(place);
            work(&RjcEntry { key: key.clone(), value: value.clone() });
        }
    }
    fn holds(&self, item: &RjcEntry<K, V>) -> bool {
        let place = self.0.find(&item.key);
        place >= 0 && self.0.pair(place).1.same(&item.value)
    }
}

/** The values of a map, where something only reads them. */
#[allow(dead_code)]
struct RjcValues<'a, K, V>(&'a RjcMap<K, V>);

impl<K: RjcElement, V: RjcElement> RjcSource<V> for RjcValues<'_, K, V> {
    fn count(&self) -> usize {
        self.0.size() as usize
    }
    fn each(&self, mut work: impl FnMut(&V)) {
        self.0.places().for_each(|place| work(&self.0.pair(place).1));
    }
    fn holds(&self, item: &V) -> bool {
        self.0.places().any(|place| self.0.pair(place).1.same(item))
    }
}

impl<K: RjcElement, V: RjcElement, T> RjcWalk<T> for RjcMap<K, V> {
    fn first_place(&self) -> i64 {
        self.start()
    }
    fn next_place(&self, place: i64) -> i64 {
        self.after(place)
    }
    fn drop_place(&mut self, place: i64, _: &mut Vec<T>) -> Result<i64, JavaFault> {
        self.writable()?;
        Ok(self.take_and_go(place))
    }
}
