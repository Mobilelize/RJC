//! The work of IoKernels.java written in Rust: kernel, units, ns per unit, result.
use std::fs::File;
use std::hint::black_box;
use std::io::{BufRead, BufReader, BufWriter, Read, Write};
use std::net::{TcpListener, TcpStream};
use std::path::{Path, PathBuf};
use std::time::{Duration, Instant};

fn write_lines(path: &Path, count: usize) -> i64 {
    let mut writer = BufWriter::new(File::create(path).unwrap());
    for index in 0..count { writer.write_all(if index % 2 == 0 { b"a line of some length\n" } else { b"and a shorter one\n" }).unwrap(); }
    writer.flush().unwrap();
    count as i64
}

fn read_lines(path: &Path) -> i64 {
    BufReader::new(File::open(path).unwrap()).lines().map(|line| line.unwrap().len() as i64).sum()
}

fn reuse_line(path: &Path) -> i64 {
    let (mut reader, mut line, mut total) = (BufReader::new(File::open(path).unwrap()), String::new(), 0);
    while reader.read_line(&mut line).unwrap() != 0 {
        total += line.len() as i64 - 1;
        line.clear();
    }
    total
}

fn read_all(path: &Path) -> i64 {
    let mut bytes = Vec::new();
    let count = File::open(path).unwrap().read_to_end(&mut bytes).unwrap();
    count as i64 * 10 + (bytes[count / 2] % 10) as i64
}

fn small_reads(path: &Path, count: usize) -> i64 {
    let (mut file, mut room, mut total) = (File::open(path).unwrap(), vec![0; 64], 0);
    for _ in 0..count { total += file.read(&mut room).unwrap() as i64 + room[5] as i64; }
    total
}

fn open(path: &Path, count: usize) -> i64 {
    (0..count).map(|_| File::open(path).unwrap().metadata().unwrap().len() as i64).sum()
}

fn copy(from: &Path, to: &Path) -> i64 {
    std::io::copy(&mut File::open(from).unwrap(), &mut File::create(to).unwrap()).unwrap() as i64
}

fn echo(count: usize, size: usize) -> i64 {
    let listener = TcpListener::bind("127.0.0.1:0").unwrap();
    let mut one = TcpStream::connect(listener.local_addr().unwrap()).unwrap();
    let mut other = listener.accept().unwrap().0;
    one.set_nodelay(true).unwrap();
    other.set_nodelay(true).unwrap();
    let (mut message, mut total) = (vec![1u8; size], 0);
    for index in 0..count {
        one.write_all(&message).unwrap();
        other.read_exact(&mut message).unwrap();
        message[0] = index as u8 & 7;
        other.write_all(&message).unwrap();
        one.read_exact(&mut message).unwrap();
        total += message[0] as i64;
    }
    total
}

fn main() {
    let arguments: Vec<String> = std::env::args().collect();
    let only = arguments.get(2).cloned().unwrap_or_default();
    let (path, to) = (PathBuf::from(&arguments[1]).join("lines.txt"), PathBuf::from(&arguments[1]).join("other.txt"));
    write_lines(&path, 50_000);
    let size = std::fs::metadata(&path).unwrap().len() as usize / 1024;
    let kernels: [(&str, usize, &dyn Fn() -> i64); 9] = [
        ("write-lines", 50_000, &|| write_lines(&to, 50_000)),
        ("read-lines", 50_000, &|| read_lines(&path)),
        ("reuse-line", 50_000, &|| reuse_line(&path)),
        ("read-all", size, &|| read_all(&path)),
        ("small-reads", 2000, &|| small_reads(&path, 2000)),
        ("open", 100, &|| open(&path, 100)),
        ("copy", size, &|| copy(&path, &to)),
        ("echo-64", 200, &|| echo(200, 64)),
        ("echo-32k", 200, &|| echo(200, 32768)),
    ];
    for (name, units, kernel) in kernels.iter().filter(|kernel| kernel.0.contains(&only)) {
        let (mut rounds, from, mut result) = (Vec::new(), Instant::now(), 0);
        while rounds.len() < 7 || from.elapsed() < Duration::from_millis(400) {
            let start = Instant::now();
            result = black_box(kernel());
            rounds.push(start.elapsed().as_nanos() as f64 / *units as f64);
        }
        rounds.sort_by(f64::total_cmp);
        println!("{name} {units} {:.2} {result}", rounds[rounds.len() / 2]);
    }
}
