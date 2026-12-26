//! Types with private fields are objects that Java holds and closes: `rjc run BankApp.java bank.rs`.
use std::collections::HashMap;
use std::rc::Rc;
use std::sync::atomic::{AtomicI64, Ordering};

/// Java sees what an alias stands for.
type Cents = i64;
type Answer<T> = Result<T, String>;
const DAYS: usize = 3;
type Week = [Cents; DAYS];

static ALIVE: AtomicI64 = AtomicI64::new(0);

/// The values that Rust has not dropped.
pub fn alive() -> i64 {
    ALIVE.load(Ordering::Relaxed)
}

/// The fields stay in Rust. Java has a class with the methods, `Account.of("Ann")`.
pub struct Account {
    owner: String,
    balance: Cents,
    history: HashMap<String, Vec<Cents>>,
}

impl Account {
    pub fn new(owner: &str) -> Self {
        ALIVE.fetch_add(1, Ordering::Relaxed);
        Account { owner: owner.to_string(), balance: 0, history: HashMap::new() }
    }

    pub fn parse(text: &str) -> Option<Self> {
        let (owner, balance) = text.split_once('=')?;
        let balance = balance.parse().ok()?;
        let mut account = Account::new(owner);
        account.pay(balance, "opening");
        Some(account)
    }

    /// Changes the object itself. It returns the object, so that calls can follow each other.
    pub fn pay(&mut self, amount: Cents, reason: &str) -> &mut Self {
        self.balance += amount;
        self.history.entry(reason.to_string()).or_default().push(amount);
        self
    }

    pub fn balance(&self) -> Cents {
        self.balance
    }

    pub fn owner(&self) -> &str {
        &self.owner
    }

    pub fn payments(&self, reason: &str) -> Option<&Vec<Cents>> {
        self.history.get(reason)
    }

    pub fn week(&self) -> Week {
        [self.balance; DAYS]
    }

    /// Two objects in one call.
    pub fn send(&mut self, to: &mut Account, amount: Cents) -> Answer<Cents> {
        if amount > self.balance {
            return Err(format!("{} has only {}", self.owner, self.balance));
        }
        self.pay(-amount, "sent");
        to.pay(amount, "received");
        Ok(self.balance)
    }

    pub fn richer(&self, other: &Account) -> bool {
        self.balance > other.balance
    }

    /// Takes the other account: Java's object is closed after it.
    pub fn merged(mut self, other: Account) -> Account {
        self.pay(other.balance, "merged");
        self
    }

    pub fn lose(&mut self) {
        self.balance = 0;
        panic!("the money is gone");
    }
}

impl Drop for Account {
    fn drop(&mut self) {
        ALIVE.fetch_sub(1, Ordering::Relaxed);
    }
}

/// Not `Send`: only its own thread may drop it.
pub struct Ticket {
    number: Rc<i32>,
}

impl Ticket {
    pub fn new(number: i32) -> Answer<Ticket> {
        if number < 0 {
            return Err("no such ticket".to_string());
        }
        Ok(Ticket { number: Rc::new(number) })
    }

    pub fn copy(&self) -> Ticket {
        Ticket { number: self.number.clone() }
    }

    pub fn copies(&self) -> usize {
        Rc::strong_count(&self.number)
    }
}

pub fn total(one: &Account, amounts: &[Cents]) -> Cents {
    one.balance + amounts.iter().sum::<Cents>()
}
