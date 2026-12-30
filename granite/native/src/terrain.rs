//! The block-by-block part of terrain generation: interpolate the noise grid, apply the density formula, smooth around structures,
//! and mark the blocks that need Minecraft's own rules (water, lava and caves where the density is not above 0; ore veins).

pub const HEAD: usize = 24;
/// The largest cell: 8 x 8 x 4 in the End, 4 x 4 x 8 elsewhere.
const MAX: usize = 256;
const REGS: usize = 48;
type Lane = [f64; MAX];

pub struct Slab {
    /// Cell width (x and z) and height, in blocks.
    w: usize, h: usize,
    cells_y: usize, cells_z: usize,
    inputs: usize,
    pub ops: usize, pub consts: usize,
    /// Registers that hold the results; -1 without ore veins.
    density: usize, toggle: i32, ridged: i32,
    /// Block position of the first cell.
    x: i32, y: i32, z: i32,
    pub pieces: usize, pub junctions: usize,
    /// Ore vein heights: copper min and max, iron min and max.
    veins: [i32; 4],
}

impl Slab {
    pub fn read(h: &[i32]) -> Slab {
        let u = |i: usize| h[i].max(0) as usize;
        Slab { w: u(0), h: u(1), cells_y: u(2), cells_z: u(3), inputs: u(4), ops: u(5), consts: u(6), density: u(7), toggle: h[8], ridged: h[9],
               x: h[10], y: h[11], z: h[12], pieces: u(13), junctions: u(14), veins: [h[15], h[16], h[17], h[18]] }
    }
    pub fn valid(&self) -> bool {
        let reg = REGS as i32;
        self.w > 0 && self.h > 0 && self.block_count() <= MAX && self.density < REGS && self.toggle < reg && self.ridged < reg
            && self.cells_y <= 512 && self.cells_z <= 16 && self.inputs <= 64 && self.ops <= 256
    }
    pub fn block_count(&self) -> usize { self.w * self.w * self.h }
    pub fn inputs(&self) -> usize { self.inputs }
    pub fn cells(&self) -> usize { self.cells_y * self.cells_z }
    pub fn noise_len(&self) -> usize { self.inputs * 2 * (self.cells_z + 1) * (self.cells_y + 1) }
}

pub struct Program<'a> { pub code: &'a [i32], pub consts: &'a [f64] }

impl Program<'_> {
    pub fn valid(&self, inputs: usize) -> bool {
        self.code.chunks_exact(5).enumerate().all(|(i, op)| {
            let before = |r: i32| r >= 0 && (r as usize) < i;
            let constant = |c: i32, count: usize| c >= 0 && c as usize + count <= self.consts.len();
            i < REGS && op[1] as usize == i && match op[0] {
                0 | 1 => op[2] >= 0 && (op[2] as usize) < inputs,
                2 => constant(op[2], 1),
                3..=6 => before(op[2]) && before(op[3]),
                7 | 8 => before(op[2]) && constant(op[3], 1),
                9..=15 | 19 => before(op[2]),
                16 => before(op[2]) && constant(op[3], 2),
                17 => before(op[2]) && constant(op[3], 2) && before(op[4]) && before(op[4] + 1),
                18 => constant(op[2], 4),
                _ => false,
            }
        })
    }
}

/// ints: the affected box (6), then 8 per piece (kind, box, ground y), then 3 per junction (x, ground y, z).
pub struct Beard<'a> { pub ints: &'a [i32], pub pieces: usize, pub kernel: &'a [f32] }
pub struct Out<'a> { pub density: &'a mut [f64], pub toggle: &'a mut [f64], pub ridged: &'a mut [f64], pub masks: &'a mut [u64] }

pub fn run(s: &Slab, p: &Program, noise: &[f64], beard: Option<&Beard>, out: Out) {
    #[cfg(target_arch = "x86_64")]
    if std::arch::is_x86_feature_detected!("avx2") {
        return unsafe { run_avx2(s, p, noise, beard, out) };
    }
    run_any(s, p, noise, beard, out)
}

/// The same code, compiled for processors with AVX2 (4 blocks at a time). Rust never fuses operations, so the results are the same.
#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2")]
fn run_avx2(s: &Slab, p: &Program, noise: &[f64], beard: Option<&Beard>, out: Out) {
    run_any(s, p, noise, beard, out)
}

#[inline(always)] fn lerp(t: f64, a: f64, b: f64) -> f64 { a + t * (b - a) }
#[inline(always)] fn clamp(v: f64, lo: f64, hi: f64) -> f64 { if v < lo { lo } else if v < hi { v } else { hi } }
#[inline(always)] fn min(a: f64, b: f64) -> f64 { if a < b { a } else { b } }
#[inline(always)] fn max(a: f64, b: f64) -> f64 { if a > b { a } else { b } }
#[inline(always)] fn clamped_lerp(t: f64, a: f64, b: f64) -> f64 { if t < 0.0 { a } else if t > 1.0 { b } else { lerp(t, a, b) } }
#[inline(always)] fn clamped_map(v: f64, from0: f64, from1: f64, to0: f64, to1: f64) -> f64 { clamped_lerp((v - from0) / (from1 - from0), to0, to1) }

#[inline(always)]
fn run_any(s: &Slab, p: &Program, noise: &[f64], beard: Option<&Beard>, out: Out) {
    let (w, h, n) = (s.w, s.h, s.block_count());
    let plane = (s.cells_z + 1) * (s.cells_y + 1);
    let mut r: Box<[Lane; REGS]> = vec![[0.0; MAX]; REGS].into_boxed_slice().try_into().unwrap();
    // Position within the cell of each block, as Java computes it: y from the top down, then x, then z.
    let (mut fx, mut fy, mut fz) = ([0.0; MAX], [0.0; MAX], [0.0; MAX]);
    for i in 0..n {
        fz[i] = (i % w) as f64 / w as f64;
        fx[i] = (i / w % w) as f64 / w as f64;
        fy[i] = (h - 1 - i / (w * w)) as f64 / h as f64;
    }
    for cz in 0..s.cells_z {
        for cy in 0..s.cells_y {
            let cell = cz * s.cells_y + cy;
            let (bx, by, bz) = (s.x, s.y + (cy * h) as i32, s.z + (cz * w) as i32);
            for op in p.code.chunks_exact(5) {
                let (kind, d, a, b, c) = (op[0], op[1] as usize % REGS, op[2] as usize, op[3] as usize, op[4] as usize);
                // Java gives every operation a register of its own, and `valid` checked it: the target is never one of the inputs.
                let target: *mut Lane = &mut r[d];
                {
                    let k = |i: usize| p.consts[i];
                    let ra = &r[a % REGS];
                    let rb = &r[b % REGS];
                    let rc = &r[c % REGS];
                    let o = unsafe { &mut (&mut *target)[..n] };
                    macro_rules! each { ($i:ident, $e:expr) => { for $i in 0..n { o[$i] = $e; } } }
                    match kind {
                        // 0, 1: interpolated input a. Minecraft interpolates x, y, z when it fills a cell, and y, x, z block by block.
                        0 | 1 => {
                            let at = |x: usize, z: usize, y: usize| noise[a * 2 * plane + x * plane + z * (s.cells_y + 1) + y];
                            let (n000, n001, n100, n101) = (at(0, cz, cy), at(0, cz + 1, cy), at(1, cz, cy), at(1, cz + 1, cy));
                            let (n010, n011, n110, n111) = (at(0, cz, cy + 1), at(0, cz + 1, cy + 1), at(1, cz, cy + 1), at(1, cz + 1, cy + 1));
                            if kind == 0 {
                                each!(i, lerp(fz[i], lerp(fy[i], lerp(fx[i], n000, n100), lerp(fx[i], n010, n110)),
                                                     lerp(fy[i], lerp(fx[i], n001, n101), lerp(fx[i], n011, n111))));
                            } else {
                                each!(i, lerp(fz[i], lerp(fx[i], lerp(fy[i], n000, n010), lerp(fy[i], n100, n110)),
                                                     lerp(fx[i], lerp(fy[i], n001, n011), lerp(fy[i], n101, n111))));
                            }
                        }
                        2 => { let v = k(a); each!(i, { let _ = i; v }) }
                        3 => each!(i, ra[i] + rb[i]),
                        4 => each!(i, ra[i] * rb[i]),
                        5 => each!(i, min(ra[i], rb[i])),
                        6 => each!(i, max(ra[i], rb[i])),
                        7 => { let v = k(b); each!(i, ra[i] + v) }
                        8 => { let v = k(b); each!(i, ra[i] * v) }
                        9 => each!(i, ra[i].abs()),
                        10 => each!(i, ra[i] * ra[i]),
                        11 => each!(i, ra[i] * ra[i] * ra[i]),
                        12 => each!(i, if ra[i] > 0.0 { ra[i] } else { ra[i] * 0.5 }),
                        13 => each!(i, if ra[i] > 0.0 { ra[i] } else { ra[i] * 0.25 }),
                        14 => each!(i, 1.0 / ra[i]),
                        15 => each!(i, { let c = clamp(ra[i], -1.0, 1.0); c / 2.0 - c * c * c / 24.0 }),
                        16 => { let (lo, hi) = (k(b), k(b + 1)); each!(i, clamp(ra[i], lo, hi)) }
                        // a in [consts b, consts b + 1) ? register c : register c + 1 (Java copies the two results next to each other)
                        17 => { let (lo, hi, rd) = (k(b), k(b + 1), &r[(c + 1) % REGS]); each!(i, if ra[i] >= lo && ra[i] < hi { rc[i] } else { rd[i] }) }
                        18 => {
                            let (y0, y1, v0, v1) = (k(a), k(a + 1), k(a + 2), k(a + 3));
                            for layer in 0..h {
                                let v = clamped_map((by + (h - 1 - layer) as i32) as f64, y0, y1, v0, v1);
                                o[layer * w * w..(layer + 1) * w * w].fill(v);
                            }
                        }
                        19 => o.copy_from_slice(&ra[..n]),
                        _ => {}
                    }
                }
            }

            if let Some(b) = beard {
                b.add(&mut r[s.density], w, h, bx, by, bz);
            }
            let (from, to) = (cell * n, (cell + 1) * n);
            out.density[from..to].copy_from_slice(&r[s.density][..n]);
            let mut open = [0u64; 4];
            for (i, &d) in r[s.density][..n].iter().enumerate() {
                open[i >> 6] |= (!(d > 0.0) as u64) << (i & 63);
            }
            let mut vein = [0u64; 4];
            if s.toggle >= 0 && by + h as i32 > s.veins[0].min(s.veins[2]) && by <= s.veins[1].max(s.veins[3]) {
                let t = &r[s.toggle as usize];
                for i in 0..n {
                    let y = by + (h - 1 - i / (w * w)) as i32;
                    let (lo, hi) = if t[i] > 0.0 { (s.veins[0], s.veins[1]) } else { (s.veins[2], s.veins[3]) };
                    let (top, bottom) = (hi - y, y - lo);
                    if bottom >= 0 && top >= 0 {
                        let edge = clamped_map(top.min(bottom) as f64, 0.0, 20.0, -0.2, 0.0);
                        vein[i >> 6] |= (!(t[i].abs() + edge < 0.4f32 as f64) as u64) << (i & 63);
                    }
                }
                if vein != [0; 4] {
                    out.toggle[from..to].copy_from_slice(&t[..n]);
                    out.ridged[from..to].copy_from_slice(&r[s.ridged as usize][..n]);
                }
            }
            out.masks[cell * 8..cell * 8 + 4].copy_from_slice(&open);
            out.masks[cell * 8 + 4..cell * 8 + 8].copy_from_slice(&vein);
        }
    }
}

impl Beard<'_> {
    /// Adds what Minecraft's Beardifier returns for each block of the cell.
    #[inline(always)]
    fn add(&self, d: &mut Lane, w: usize, h: usize, bx: i32, by: i32, bz: i32) {
        let bb = &self.ints[..6];
        let (w1, h1) = (w as i32 - 1, h as i32 - 1);
        if bx + w1 < bb[0] || by + h1 < bb[1] || bz + w1 < bb[2] || bx > bb[3] || by > bb[4] || bz > bb[5] {
            return;
        }
        let (pieces, junctions) = self.ints[6..].split_at(self.pieces * 8);
        let mut i = 0;
        for layer in 0..h as i32 {
            let y = by + h1 - layer;
            for x in bx..=bx + w1 {
                for z in bz..=bz + w1 {
                    if x >= bb[0] && x <= bb[3] && z >= bb[2] && z <= bb[5] && y >= bb[1] && y <= bb[4] {
                        let mut v = 0.0;
                        for p in pieces.chunks_exact(8) {
                            let dx = 0.max((p[1] - x).max(x - p[4]));
                            let dz = 0.max((p[3] - z).max(z - p[6]));
                            let up = y - p[7];
                            v += match p[0] {
                                1 => bury(dx as f64, up as f64 / 2.0, dz as f64),
                                2 => self.beard(dx, up, dz, up) * 0.8,
                                3 => self.beard(dx, 0.max((p[7] - y).max(y - p[5])), dz, up) * 0.8,
                                4 => bury(dx as f64 / 2.0, 0.max((p[2] - y).max(y - p[5])) as f64 / 2.0, dz as f64 / 2.0) * 0.8,
                                _ => 0.0,
                            };
                        }
                        for j in junctions.chunks_exact(3) {
                            let dy = y - j[1];
                            v += self.beard(x - j[0], dy, z - j[2], dy) * 0.4;
                        }
                        d[i] += v;
                    }
                    i += 1;
                }
            }
        }
    }

    #[inline(always)]
    fn beard(&self, dx: i32, dy: i32, dz: i32, to_ground: i32) -> f64 {
        let (xi, yi, zi) = (dx + 12, dy + 12, dz + 12);
        if !(0..24).contains(&xi) || !(0..24).contains(&yi) || !(0..24).contains(&zi) {
            return 0.0;
        }
        let dy = to_ground as f64 + 0.5;
        let square = dx as f64 * dx as f64 + dy * dy + dz as f64 * dz as f64;
        let value = -dy * fast_inv_sqrt(square / 2.0) / 2.0;
        value * self.kernel[(zi * 576 + xi * 24 + yi) as usize] as f64
    }
}

#[inline(always)]
fn bury(dx: f64, dy: f64, dz: f64) -> f64 {
    clamped_map((dx * dx + dy * dy + dz * dz).sqrt(), 0.0, 6.0, 1.0, 0.0)
}

/// Mth.fastInvSqrt: the famous bit trick, which Minecraft's terrain depends on being exactly this inexact.
#[inline(always)]
fn fast_inv_sqrt(x: f64) -> f64 {
    let y = f64::from_bits((6910469410427058090i64 - (x.to_bits() as i64 >> 1)) as u64);
    y * (1.5 - 0.5 * x * y * y)
}
