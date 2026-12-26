//! Enums with fields, methods, maps and tuples: `rjc run MarketApp.java market.rs`.
use std::collections::{BTreeMap, HashMap as Map, HashSet};

/// A sealed interface in Java, with a record for each value: `Payment.Card`.
#[derive(Clone, Debug, PartialEq)]
pub enum Payment {
    Cash,
    Card { number: String, limit: u32 },
    Split(Box<Payment>, Box<Payment>),
    Money(Money),
}

/// `record Money(long value)`.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash, PartialOrd, Ord)]
pub struct Money(pub i64);

/// Numbers only, so native Java code has it too.
#[derive(Clone, Copy)]
pub struct Point {
    pub x: f64,
    pub y: f64,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum Fruit {
    Apple,
    RedPlum,
}

/// No function names this type; its methods are enough.
#[derive(Clone, Debug)]
pub struct Basket {
    pub owner: String,
    pub prices: BTreeMap<String, Money>,
    pub counts: Map<Fruit, u32>,
    pub corner: [f64; 2],
}

impl Basket {
    /// `Basket.of` in Java, where new is a word of the language.
    pub fn new(owner: &str) -> Self {
        Basket { owner: owner.to_string(), prices: BTreeMap::new(), counts: Map::new(), corner: [0.5, 1.5] }
    }

    /// Java's record does not change: the changed one is the result.
    pub fn add(&mut self, name: &str, price: Money) {
        self.prices.insert(name.to_string(), price);
    }

    /// The changed basket and what it gives.
    pub fn take(&mut self, name: &str) -> Option<Money> {
        self.prices.remove(name)
    }

    pub fn pay(&mut self, payment: Payment) -> Result<(), String> {
        let total = self.total();
        if payment.covers(total) {
            self.prices.clear();
            return Ok(());
        }
        Err(format!("{payment:?} does not cover {}", total.0))
    }

    pub fn total(&self) -> Money {
        Money(self.prices.values().map(|price| price.0).sum())
    }

    pub fn pick(mut self, fruits: &[Fruit]) -> Basket {
        for fruit in fruits {
            *self.counts.entry(*fruit).or_default() += 1;
        }
        self
    }

    /// Java has the field's accessor by this name, so this one is only `Market.basketOwner`.
    pub fn owner(&self) -> &str {
        &self.owner
    }

    /// Java does not get what a changed value lends.
    pub fn first(&mut self) -> Option<&mut Money> {
        self.prices.values_mut().next()
    }
}

impl Payment {
    pub fn covers(&self, total: Money) -> bool {
        match self {
            Payment::Cash => true,
            Payment::Card { limit, .. } => total.0 <= i64::from(*limit),
            Payment::Split(one, other) => one.covers(Money(total.0 / 2)) && other.covers(Money(total.0 - total.0 / 2)),
            Payment::Money(money) => *money >= total,
        }
    }

    pub fn parts(self) -> Vec<Payment> {
        match self {
            Payment::Split(one, other) => vec![*one, *other],
            other => vec![other],
        }
    }

    pub fn card(number: &str) -> Payment {
        Payment::Card { number: number.to_string(), limit: 100 }
    }
}

impl Point {
    pub fn length(&self) -> f64 {
        self.x.hypot(self.y)
    }

    pub fn doubled(&mut self) {
        self.x *= 2.0;
        self.y *= 2.0;
    }

    pub fn middle(points: &[Point]) -> Self {
        let (x, y) = points.iter().fold((0.0, 0.0), |sum, point| (sum.0 + point.x, sum.1 + point.y));
        Point { x: x / points.len() as f64, y: y / points.len() as f64 }
    }
}

impl Fruit {
    pub fn other(self) -> Fruit {
        match self {
            Fruit::Apple => Fruit::RedPlum,
            Fruit::RedPlum => Fruit::Apple,
        }
    }
}

pub fn words(text: &str) -> BTreeMap<&str, usize> {
    let mut found = BTreeMap::new();
    for word in text.split_whitespace() {
        *found.entry(word).or_insert(0) += 1;
    }
    found
}

pub fn sum(values: &Map<String, i32>) -> i32 {
    values.values().sum()
}

pub fn shared(one: HashSet<i64>, other: &HashSet<i64>) -> HashSet<i64> {
    one.intersection(other).copied().collect()
}

pub fn bounds(values: &[f64]) -> Option<(f64, f64)> {
    let first = *values.first()?;
    Some(values.iter().fold((first, first), |(low, high), &value| (low.min(value), high.max(value))))
}

pub fn turned(pair: (String, Fruit), row: [i32; 3]) -> (Fruit, String, [i32; 3]) {
    (pair.1, pair.0, [row[2], row[1], row[0]])
}
