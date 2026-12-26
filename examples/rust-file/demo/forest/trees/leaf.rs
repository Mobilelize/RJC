//! A module in a module. forest.rs passes its functions on to Java.
use super::Kind;
use crate::trees::Season;

pub fn color(kind: Kind, season: Season) -> String {
    match (kind, season) {
        (Kind::Pine, _) => "green".to_string(),
        (Kind::Oak, Season::Autumn) => "red".to_string(),
        (Kind::Oak, Season::DeepWinter) => panic!("an oak has no leaves in winter"),
        _ => "light green".to_string(),
    }
}

pub fn leaves(rings: u32) -> u64 {
    1 << rings
}
