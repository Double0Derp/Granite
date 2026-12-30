//! Prints a fingerprint of many calculated cells and biome lookups. It has to be the same on every system and processor.
use granite_native::*;
fn main() {
    let mut seed = 0x9E3779B97F4A7C15u64;
    let mut next = move || { seed ^= seed << 13; seed ^= seed >> 7; seed ^= seed << 17; seed };
    let mut hash = 0xcbf29ce484222325u64;
    let mut mix = |v: u64| { hash = (hash ^ v).wrapping_mul(0x100000001b3); };
    let consts = [0.64, -1.0, 1.0, -64.0, 40.0, 0.0, 1.5, 0.25];
    let code: Vec<i32> = [[0, 0, 0, 0, 0], [0, 1, 1, 0, 0], [15, 2, 0, 0, 0], [9, 3, 1, 0, 0], [18, 4, 3, 0, 0], [4, 5, 3, 4, 0], [6, 6, 2, 5, 0],
        [16, 7, 6, 1, 0], [19, 8, 2, 0, 0], [19, 9, 7, 0, 0], [17, 10, 1, 1, 8], [1, 11, 2, 0, 0], [1, 12, 3, 0, 0], [7, 13, 10, 7, 0]].concat();
    let kernel: Vec<f32> = (0..13824).map(|i| 1.0 / (1.0 + i as f32)).collect();
    for round in 0..200 {
        let (cy, cz) = (48usize, 4usize);
        let noise: Vec<f64> = (0..4 * 2 * 5 * 49).map(|_| (next() >> 12) as f64 / (1u64 << 51) as f64 - 1.0).collect();
        let head = [4, 8, cy as i32, cz as i32, 4, 14, 8, 13, 11, 12, round * 16, -64, -round * 16, 4, 1, 0, 50, -60, -8, 0, 0, 0, 0, 0];
        let (x, z) = (round * 16, -round * 16);
        let mut beard = vec![x - 30, -60, z - 30, x + 40, 200, z + 40];
        for kind in 1..5 { beard.extend([kind, x - 4, 20 * kind, z + 2, x + 7, 20 * kind + 9, z + 9, 20 * kind + 1]); }
        beard.extend([x + 5, 70, z + 5]);
        let n = cy * cz * 128;
        let (mut d, mut t, mut r, mut m) = (vec![0.0; n], vec![0.0; n], vec![0.0; n], vec![0u64; cy * cz * 8]);
        let status = unsafe { granite_slab(head.as_ptr(), code.as_ptr(), consts.as_ptr(), noise.as_ptr(), beard.as_ptr(), kernel.as_ptr(), d.as_mut_ptr(), t.as_mut_ptr(), r.as_mut_ptr(), m.as_mut_ptr()) };
        assert_eq!(status, 0);
        d.iter().chain(&t).chain(&r).for_each(|v| mix(v.to_bits()));
        m.iter().for_each(|v| mix(*v));
    }
    println!("{:016x}", hash);
}
