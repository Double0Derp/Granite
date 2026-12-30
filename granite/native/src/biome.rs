//! Climate.RTree: which biome's climate is closest to a point. The search visits nodes in Minecraft's order, because the order decides
//! between equally close biomes.

const DIMS: usize = 7;
const WIDTH: usize = 8;

/// Up to 6 children (Minecraft's limit), stored so that all of them are compared at once.
#[repr(C)]
struct Branch {
    min: [[i32; WIDTH]; DIMS],
    max: [[i32; WIDTH]; DIMS],
    /// >= 0: a branch; < 0: leaf number !child.
    child: [i32; WIDTH],
    count: usize,
}

pub struct Tree { branches: Vec<Branch>, leaves: Vec<[i32; DIMS * 2]> }

impl Tree {
    /// `data`: for each branch its child count, then 8 times (child, 7 mins and maxes). Branch 0 is the root; children come after parents.
    pub fn new(data: &[i32], branches: usize, leaves: usize) -> Option<Tree> {
        const SIZE: usize = 1 + WIDTH * (1 + DIMS * 2);
        if branches == 0 || data.len() != branches * SIZE { return None; }
        let mut tree = Tree { branches: Vec::with_capacity(branches), leaves: vec![[0; DIMS * 2]; leaves] };
        for (i, b) in data.chunks_exact(SIZE).enumerate() {
            let count = usize::try_from(b[0]).ok().filter(|c| (1..=WIDTH).contains(c))?;
            let mut out = Branch { min: [[0; WIDTH]; DIMS], max: [[0; WIDTH]; DIMS], child: [0; WIDTH], count };
            for (c, entry) in b[1..].chunks_exact(1 + DIMS * 2).take(count).enumerate() {
                let child = entry[0];
                if child >= 0 && (child as usize <= i || child as usize >= branches) || child < 0 && !child as usize >= leaves { return None; }
                out.child[c] = child;
                for d in 0..DIMS {
                    out.min[d][c] = entry[1 + d * 2];
                    out.max[d][c] = entry[2 + d * 2];
                }
                if child < 0 { tree.leaves[!child as usize].copy_from_slice(&entry[1..]); }
            }
            tree.branches.push(out);
        }
        Some(tree)
    }

    pub fn search(&self, target: &[i32; DIMS], last: i32) -> i32 {
        #[cfg(target_arch = "x86_64")]
        if std::arch::is_x86_feature_detected!("avx2") {
            return unsafe { self.search_avx2(target, last) };
        }
        self.search_any(target, last)
    }

    #[cfg(target_arch = "x86_64")]
    #[target_feature(enable = "avx2")]
    fn search_avx2(&self, target: &[i32; DIMS], last: i32) -> i32 { self.search_any(target, last) }

    #[inline(always)]
    fn search_any(&self, target: &[i32; DIMS], last: i32) -> i32 {
        let mut best = last;
        let mut distance = i64::MAX;
        if last >= 0 && (last as usize) < self.leaves.len() {
            let leaf = &self.leaves[last as usize];
            distance = (0..DIMS).map(|d| square(gap(target[d], leaf[d * 2], leaf[d * 2 + 1]))).sum();
        } else {
            best = -1;
        }
        // The path from the root: branch, next child, distances of all its children.
        let mut stack = [(0usize, 0usize, [0i64; WIDTH]); 16];
        let mut depth = 0;
        stack[0] = (0, 0, self.distances(0, target));
        loop {
            let (branch, next, distances) = &mut stack[depth];
            let b = &self.branches[*branch];
            if *next == b.count {
                if depth == 0 { return best; }
                depth -= 1;
                continue;
            }
            let c = *next;
            *next += 1;
            if distance > distances[c] {
                if b.child[c] < 0 {
                    distance = distances[c];
                    best = !b.child[c];
                } else if depth + 1 < stack.len() {
                    let child = b.child[c] as usize;
                    depth += 1;
                    stack[depth] = (child, 0, self.distances(child, target));
                }
            }
        }
    }

    #[inline(always)]
    fn distances(&self, branch: usize, target: &[i32; DIMS]) -> [i64; WIDTH] {
        let b = &self.branches[branch];
        let mut sum = [0i64; WIDTH];
        for d in 0..DIMS {
            for c in 0..WIDTH { sum[c] += square(gap(target[d], b.min[d][c], b.max[d][c])); }
        }
        sum
    }
}

#[inline(always)] fn gap(t: i32, min: i32, max: i32) -> i32 { (t - max).max(min - t).max(0) }
#[inline(always)] fn square(v: i32) -> i64 { v as i64 * v as i64 }
