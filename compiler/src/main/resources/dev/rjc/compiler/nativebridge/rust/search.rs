//! str::find with vector code. Appended by RustKernelEmitter when the library looks for a piece of a text. Written without
//! unsafe: LLVM makes vector instructions of the comparison of 64 bytes, on every processor.

/** Whether the piece may start at one of these N places: its first and its last byte are there. LLVM makes vector code of it. */
#[allow(dead_code)]
#[inline(always)]
fn __rjc_may_start<const N: usize>(firsts: &[u8], lasts: &[u8], first: u8, last: u8) -> [u8; N] {
    let (firsts, lasts): (&[u8; N], &[u8; N]) = (firsts.try_into().unwrap(), lasts.try_into().unwrap());
    std::array::from_fn(|at| if (firsts[at] == first) & (lasts[at] == last) { 0xff } else { 0 })
}

/** The first place of a piece in a text, from a place on, in bytes: str::find, whose search has no vector code. */
#[allow(dead_code)]
fn __rjc_find(text: &str, piece: &str, from: usize) -> Option<usize> {
    let (all, wanted) = (&text.as_bytes()[from..], piece.as_bytes());
    // std has a form for the empty piece and memchr for one byte, and is as fast in a short text.
    if wanted.len() < 2 || all.len() < wanted.len() + 63 {
        return text[from..].find(piece).map(|at| at + from);
    }
    let end = wanted.len() - 1;
    let (first, last, places) = (wanted[0], wanted[end], all.len() - end);
    let (mut at, mut compared) = (0, 0);
    loop {
        // 64 places at once while there are so many.
        while places - at >= 64 {
            let some = __rjc_may_start::<64>(&all[at..at + 64], &all[at + end..at + end + 64], first, last);
            if some.iter().fold(0, |any, one| any | one) != 0 {
                break;
            }
            at += 64;
        }
        if at == places {
            return None;
        }
        // The last 16 places may have been looked at before.
        at = at.min(places - 16);
        let mut some = u128::from_le_bytes(__rjc_may_start(&all[at..at + 16], &all[at + end..at + end + 16], first, last));
        while some != 0 {
            let place = some.trailing_zeros() as usize / 8;
            if all[at + place..at + place + wanted.len()] == *wanted {
                return Some(from + at + place);
            }
            compared += wanted.len();
            some &= !(0xff << (8 * place));
        }
        at += 16;
        // Many starts and no match: std's search takes a time in proportion to the text, whatever is in it.
        if compared > 4 * at + 1024 {
            // A piece starts where a letter does, and this place may be inside one.
            let next = (from + at..text.len()).find(|&place| text.is_char_boundary(place)).unwrap_or(text.len());
            return text[next..].find(piece).map(|rest| rest + next);
        }
    }
}
