use std::collections::HashMap;
use std::io::{Read, Write};
use std::net::{TcpListener, TcpStream};

/// Counts the words of a text, which goes through a file and another thread on its way.
pub fn words(text: &str) -> i32 {
    let path = std::env::temp_dir().join(format!("rjc-every-system-{}.txt", std::process::id()));
    std::fs::write(&path, text).unwrap();
    assert_eq!(std::fs::metadata(&path).unwrap().len(), text.len() as u64);
    let read = std::fs::read_to_string(&path).unwrap();
    std::fs::remove_file(&path).unwrap();
    std::thread::spawn(move || {
        let mut counts = HashMap::new();
        for word in read.split_whitespace() {
            *counts.entry(word.to_owned()).or_insert(0) += 1;
        }
        counts.values().sum()
    })
    .join()
    .unwrap()
}

/// Sends a text to itself over the network of this computer.
pub fn echo(text: &str) -> String {
    let listener = TcpListener::bind("127.0.0.1:0").unwrap();
    let address = listener.local_addr().unwrap();
    let sent = text.to_owned();
    let sender = std::thread::spawn(move || TcpStream::connect(address).unwrap().write_all(sent.as_bytes()).unwrap());
    let mut received = String::new();
    listener.accept().unwrap().0.read_to_string(&mut received).unwrap();
    sender.join().unwrap();
    received
}

/// Mathematics comes from the system's own library.
pub fn wave(x: f64) -> f64 {
    x.sin() * x.exp().ln() + x.powf(1.5)
}

/// Fails for an even number; Java gets an exception.
pub fn odd(x: i32) -> i32 {
    if x % 2 == 0 {
        panic!("{x} is even")
    }
    x
}
