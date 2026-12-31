//! Granite's native terrain math, called from Java (dev.granite.core.rust.Native).
//!
//! Every result has to equal Minecraft's own Java result to the last bit, or new chunks would not fit old ones. So this uses only
//! plain IEEE operations in Minecraft's order: no fused multiply-add, no fast-math, no maths library.

mod biome;
mod terrain;

use std::slice::from_raw_parts;
use terrain::{Beard, Out, Program, Slab};

/// Goes up whenever a signature or layout changes; Java refuses a library with another number.
pub const ABI: i32 = 2;

/// Evaluates one slab of a chunk: all cells with the same cell x.
///
/// `head`: see `Slab::read`. `code`: 5 ints per operation. `consts`: numbers the code refers to. `noise`: for each interpolated
/// input the two noise slices, each `(cells_z + 1) * (cells_y + 1)` numbers with y running fastest.
/// `beard_i`, `beard_d`: structure pieces, or null. `density`, `toggle`: one number per block. `masks`: 8 words per cell.
///
/// # Safety
/// The pointers must cover the sizes that `head` describes. Java allocates them from the same numbers.
pub unsafe fn granite_slab(
    head: *const i32, code: *const i32, consts: *const f64, noise: *const f64, beard_i: *const i32, kernel: *const f32,
    density: *mut f64, toggle: *mut f64, ridged: *mut f64, masks: *mut u64,
) -> i32 {
    unsafe {
        let s = Slab::read(from_raw_parts(head, terrain::HEAD));
        if !s.valid() {
            return -1;
        }
        let code = from_raw_parts(code, s.ops * 5);
        let consts = from_raw_parts(consts, s.consts);
        let program = Program { code, consts };
        if !program.valid(s.inputs()) {
            return -2;
        }
        let noise = from_raw_parts(noise, s.noise_len());
        let beard = if s.pieces + s.junctions == 0 { None } else {
            Some(Beard { ints: from_raw_parts(beard_i, 6 + s.pieces * 8 + s.junctions * 3), pieces: s.pieces, kernel: from_raw_parts(kernel, 13824) })
        };
        let blocks = s.cells() * s.block_count();
        let out = Out {
            density: std::slice::from_raw_parts_mut(density, blocks),
            toggle: std::slice::from_raw_parts_mut(toggle, blocks),
            ridged: std::slice::from_raw_parts_mut(ridged, blocks),
            masks: std::slice::from_raw_parts_mut(masks, s.cells() * 8),
        };
        terrain::run(&s, &program, noise, beard.as_ref(), out);
    }
    0
}

/// Builds a biome tree that lives until the server stops. Null if the data makes no sense.
///
/// # Safety
/// `data` must hold `len` numbers.
pub unsafe fn granite_biome_tree(data: *const i32, len: i64, branches: i32, leaves: i32) -> *const biome::Tree {
    let data = unsafe { from_raw_parts(data, len.max(0) as usize) };
    match biome::Tree::new(data, branches.max(0) as usize, leaves.max(0) as usize) {
        Some(tree) => Box::into_raw(Box::new(tree)),
        None => std::ptr::null(),
    }
}

/// The number of the closest leaf. `last` is what this thread found before (-1: nothing), which Minecraft starts from.
///
/// # Safety
/// `tree` must come from `granite_biome_tree`.
pub unsafe fn granite_biome(tree: *const biome::Tree, a: i32, b: i32, c: i32, d: i32, e: i32, f: i32, last: i32) -> i32 {
    unsafe { &*tree }.search(&[a, b, c, d, e, f, 0], last)
}

/// What Java calls (dev.granite.core.rust.Native). Addresses are numbers; the first two arguments of every function are JNI's own.
mod jni {
    use super::*;
    use std::ffi::c_void;

    type Env = *const *const *const c_void;

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_dev_granite_core_rust_Native_abi(_: Env, _: *const c_void) -> i32 { ABI }

    /// JNI's GetDirectBufferAddress, which is entry 230 of its function table on every Java.
    #[unsafe(no_mangle)]
    pub unsafe extern "system" fn Java_dev_granite_core_rust_Native_address(env: Env, _: *const c_void, buffer: *const c_void) -> i64 {
        unsafe {
            let get: extern "system" fn(Env, *const c_void) -> *mut c_void = std::mem::transmute(*(*env).add(230));
            get(env, buffer) as i64
        }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "system" fn Java_dev_granite_core_rust_Native_slab(
        _: Env, _: *const c_void, head: i64, code: i64, consts: i64, noise: i64, beard: i64, kernel: i64, density: i64, toggle: i64, ridged: i64, masks: i64,
    ) -> i32 {
        unsafe { granite_slab(head as _, code as _, consts as _, noise as _, beard as _, kernel as _, density as _, toggle as _, ridged as _, masks as _) }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "system" fn Java_dev_granite_core_rust_Native_biomeTree(_: Env, _: *const c_void, data: i64, len: i64, branches: i32, leaves: i32) -> i64 {
        unsafe { granite_biome_tree(data as _, len, branches, leaves) as i64 }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "system" fn Java_dev_granite_core_rust_Native_biome(
        _: Env, _: *const c_void, tree: i64, a: i32, b: i32, c: i32, d: i32, e: i32, f: i32, last: i32,
    ) -> i32 {
        unsafe { granite_biome(tree as _, a, b, c, d, e, f, last) }
    }
}
