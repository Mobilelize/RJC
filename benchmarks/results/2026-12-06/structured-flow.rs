#![allow(unused)]
#[inline(never)]
fn flow_state(arg0: i32, arg1: i8, arg2: bool) -> i32 {
    let mut arg1 = arg1;
    let mut local0: i32 = 0_i32;
    enum Block { B0, B1, B2, B3, B4, B5, B6, B7, B8, B9, B10, B11, B12 }
    let mut pc = Block::B12;
    loop {
        match pc {
            Block::B0 => {
                return (arg1 as i32).wrapping_add(local0);
            }
            Block::B1 => {
                return (arg1 as i32).wrapping_sub(local0);
            }
            Block::B2 => {
                pc = if arg2 { Block::B1 } else { Block::B0 };
            }
            Block::B3 => {
                pc = if (local0 > 3_i32) { Block::B4 } else { Block::B2 };
            }
            Block::B4 => {
                local0 = local0.wrapping_sub(1_i32);
                pc = Block::B3;
            }
            Block::B5 => {
                pc = if (local0 > 10_i32) { Block::B6 } else { Block::B4 };
            }
            Block::B6 => {
                local0 = local0.wrapping_sub(7_i32);
                pc = Block::B5;
            }
            Block::B7 => {
                pc = if (local0 < arg0) { Block::B11 } else { Block::B5 };
            }
            Block::B8 => {
                local0 = local0.wrapping_add(1_i32);
                pc = Block::B7;
            }
            Block::B9 => {
                pc = if (arg2 && ((arg1 as i32) < 0_i32)) { Block::B5 } else { Block::B8 };
            }
            Block::B10 => {
                arg1 = ((arg1 as i32).wrapping_add(local0) as i8);
                pc = Block::B9;
            }
            Block::B11 => {
                pc = if ((local0 & 1_i32) == 0_i32) { Block::B8 } else { Block::B10 };
            }
            Block::B12 => {
                local0 = 0_i32;
                pc = Block::B7;
            }
        }
    }
}
#[inline(never)]
fn flow_structured(arg0: i32, arg1: i8, arg2: bool) -> i32 {
    let mut arg1 = arg1;
    let mut local0: i32 = 0_i32;
    local0 = 0_i32;
    'l0: loop {
        if !((local0 < arg0)) {
            break 'l0;
        }
        'l1: {
            if ((local0 & 1_i32) == 0_i32) {
                break 'l1;
            }
            arg1 = ((arg1 as i32).wrapping_add(local0) as i8);
            if (arg2 && ((arg1 as i32) < 0_i32)) {
                break 'l0;
            }
        }
        local0 = local0.wrapping_add(1_i32);
    }
    'l2: loop {
        if !((local0 > 10_i32)) {
            break 'l2;
        }
        local0 = local0.wrapping_sub(7_i32);
    }
    'l4: loop {
        local0 = local0.wrapping_sub(1_i32);
        if !((local0 > 3_i32)) {
            break 'l4;
        }
    }
    if arg2 {
        return (arg1 as i32).wrapping_sub(local0);
    }
    return (arg1 as i32).wrapping_add(local0);
}
use std::hint::black_box; use std::time::Instant;
fn bench(name:&str,f:fn(i32,i8,bool)->i32){
    let mut best=f64::MAX; let mut sum=0i64;
    for _ in 0..15 { let t=Instant::now(); for k in 0..20 { sum+=f(black_box(2_000_000+k),black_box(3),black_box(false)) as i64; } best=best.min(t.elapsed().as_secs_f64()/20.0); }
    println!("{name}: best {:.3} ms/call, checksum {sum}", best*1e3);
}
fn main(){ for _ in 0..2 { bench("state-machine",flow_state); bench("structured",flow_structured); } }
