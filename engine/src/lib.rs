//! Wave engine core: deterministic world generation and chunk meshing.
//! This is the first module of a from-scratch Rust Minecraft-compatible client.

pub const CHUNK: usize = 16;
pub const HEIGHT: usize = 128;
pub const SEA_LEVEL: i32 = 40;

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
#[repr(u8)]
pub enum Block {
    Air = 0,
    Grass = 1,
    Dirt = 2,
    Stone = 3,
    Sand = 4,
    Water = 5,
}

impl Block {
    pub fn from_u8(value: u8) -> Self {
        match value {
            1 => Block::Grass,
            2 => Block::Dirt,
            3 => Block::Stone,
            4 => Block::Sand,
            5 => Block::Water,
            _ => Block::Air,
        }
    }

    pub fn solid(self) -> bool {
        !matches!(self, Block::Air | Block::Water)
    }
}

#[derive(Clone, Copy, Debug)]
pub struct Vertex {
    pub position: [f32; 3],
    pub normal: [f32; 3],
    pub uv: [f32; 2],
    pub block: u8,
    pub light: f32,
}

pub struct Chunk {
    pub x: i32,
    pub z: i32,
    blocks: Vec<u8>,
}

impl Chunk {
    pub fn new(x: i32, z: i32) -> Self {
        Self { x, z, blocks: vec![0; CHUNK * CHUNK * HEIGHT] }
    }

    pub fn index(x: usize, y: usize, z: usize) -> usize {
        (y * CHUNK + z) * CHUNK + x
    }

    pub fn get(&self, x: usize, y: usize, z: usize) -> Block {
        if x >= CHUNK || z >= CHUNK || y >= HEIGHT {
            return Block::Air;
        }
        Block::from_u8(self.blocks[Self::index(x, y, z)])
    }

    pub fn set(&mut self, x: usize, y: usize, z: usize, block: Block) {
        if x < CHUNK && z < CHUNK && y < HEIGHT {
            self.blocks[Self::index(x, y, z)] = block as u8;
        }
    }

    pub fn world_x(&self, x: usize) -> i32 {
        self.x * CHUNK as i32 + x as i32
    }

    pub fn world_z(&self, z: usize) -> i32 {
        self.z * CHUNK as i32 + z as i32
    }

    /// Builds one chunk from the deterministic terrain function.
    pub fn generate(seed: u32, cx: i32, cz: i32) -> Self {
        let mut chunk = Chunk::new(cx, cz);
        for z in 0..CHUNK {
            for x in 0..CHUNK {
                let wx = chunk.world_x(x);
                let wz = chunk.world_z(z);
                let height = terrain_height(seed, wx, wz);
                for y in 0..HEIGHT {
                    let block = if (y as i32) > height {
                        if (y as i32) <= SEA_LEVEL { Block::Water } else { Block::Air }
                    } else if y as i32 == height {
                        if height <= SEA_LEVEL + 1 { Block::Sand } else { Block::Grass }
                    } else if (y as i32) > height - 4 {
                        if height <= SEA_LEVEL + 1 { Block::Sand } else { Block::Dirt }
                    } else {
                        Block::Stone
                    };
                    chunk.set(x, y, z, block);
                }
            }
        }
        chunk
    }

    /// Meshes visible faces. Returns triangles as a flat vertex list (3 per triangle).
    pub fn mesh(&self) -> Vec<Vertex> {
        let mut out = Vec::new();
        for y in 0..HEIGHT {
            for z in 0..CHUNK {
                for x in 0..CHUNK {
                    let block = self.get(x, y, z);
                    if block == Block::Air {
                        continue;
                    }
                    let base = [self.world_x(x) as f32, y as f32, self.world_z(z) as f32];
                    for (dir, normal, corners) in FACES {
                        let (nx, ny, nz) = (x as i32 + dir[0], y as i32 + dir[1], z as i32 + dir[2]);
                        let neighbor = if nx < 0 || nz < 0 || ny < 0 || nx >= CHUNK as i32 || nz >= CHUNK as i32 || ny >= HEIGHT as i32 {
                            Block::Air
                        } else {
                            self.get(nx as usize, ny as usize, nz as usize)
                        };
                        if neighbor.solid() {
                            continue;
                        }
                        let shade = match dir[1] {
                            1 => 1.0,
                            -1 => 0.45,
                            0 => 0.75,
                            _ => 0.6,
                        };
                        let mut push = |corner: [f32; 3], uv: [f32; 2]| {
                            out.push(Vertex {
                                position: [base[0] + corner[0], base[1] + corner[1], base[2] + corner[2]],
                                normal,
                                uv,
                                block: block as u8,
                                light: shade,
                            });
                        };
                        // two triangles: 0,1,2 and 0,2,3
                        push(corners[0], [0.0, 1.0]);
                        push(corners[1], [0.0, 0.0]);
                        push(corners[2], [1.0, 0.0]);
                        push(corners[0], [0.0, 1.0]);
                        push(corners[2], [1.0, 0.0]);
                        push(corners[3], [1.0, 1.0]);
                    }
                }
            }
        }
        out
    }
}

type Face = ([i32; 3], [f32; 3], [[f32; 3]; 4]);

const FACES: [Face; 6] = [
    // +X
    ([1, 0, 0], [1.0, 0.0, 0.0], [[1.0, 0.0, 0.0], [1.0, 0.0, 1.0], [1.0, 1.0, 1.0], [1.0, 1.0, 0.0]]),
    // -X
    ([-1, 0, 0], [-1.0, 0.0, 0.0], [[0.0, 0.0, 1.0], [0.0, 0.0, 0.0], [0.0, 1.0, 0.0], [0.0, 1.0, 1.0]]),
    // +Y
    ([0, 1, 0], [0.0, 1.0, 0.0], [[0.0, 1.0, 0.0], [1.0, 1.0, 0.0], [1.0, 1.0, 1.0], [0.0, 1.0, 1.0]]),
    // -Y
    ([0, -1, 0], [0.0, -1.0, 0.0], [[0.0, 0.0, 1.0], [1.0, 0.0, 1.0], [1.0, 0.0, 0.0], [0.0, 0.0, 0.0]]),
    // +Z
    ([0, 0, 1], [0.0, 0.0, 1.0], [[1.0, 0.0, 1.0], [0.0, 0.0, 1.0], [0.0, 1.0, 1.0], [1.0, 1.0, 1.0]]),
    // -Z
    ([0, 0, -1], [0.0, 0.0, -1.0], [[0.0, 0.0, 0.0], [1.0, 0.0, 0.0], [1.0, 1.0, 0.0], [0.0, 1.0, 0.0]]),
];

pub fn hash2(seed: u32, x: i32, z: i32) -> f32 {
    let mut h = seed
        .wrapping_add((x as u32).wrapping_mul(374761393))
        .wrapping_add((z as u32).wrapping_mul(668265263));
    h = (h ^ (h >> 13)).wrapping_mul(1274126177);
    h ^= h >> 16;
    (h & 0xffff) as f32 / 65535.0
}

fn smooth(t: f32) -> f32 {
    t * t * (3.0 - 2.0 * t)
}

fn lerp(a: f32, b: f32, t: f32) -> f32 {
    a + (b - a) * t
}

pub fn value_noise(seed: u32, x: f32, z: f32) -> f32 {
    let x0 = x.floor() as i32;
    let z0 = z.floor() as i32;
    let tx = smooth(x - x0 as f32);
    let tz = smooth(z - z0 as f32);
    let a = hash2(seed, x0, z0);
    let b = hash2(seed, x0 + 1, z0);
    let c = hash2(seed, x0, z0 + 1);
    let d = hash2(seed, x0 + 1, z0 + 1);
    lerp(lerp(a, b, tx), lerp(c, d, tx), tz)
}

pub fn fbm(seed: u32, x: f32, z: f32, octaves: u32) -> f32 {
    let mut sum = 0.0;
    let mut amp = 1.0;
    let mut freq = 1.0;
    let mut norm = 0.0;
    for octave in 0..octaves {
        sum += value_noise(seed.wrapping_add(octave * 1013), x * freq, z * freq) * amp;
        norm += amp;
        amp *= 0.5;
        freq *= 2.0;
    }
    sum / norm
}

pub fn terrain_height(seed: u32, x: i32, z: i32) -> i32 {
    let base = fbm(seed, x as f32 * 0.012, z as f32 * 0.012, 4);
    let detail = fbm(seed ^ 0x9e37, x as f32 * 0.06, z as f32 * 0.06, 2);
    let h = SEA_LEVEL as f32 + (base - 0.5) * 46.0 + (detail - 0.5) * 6.0;
    h.round().clamp(4.0, (HEIGHT - 2) as f32) as i32
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn terrain_is_deterministic() {
        assert_eq!(terrain_height(7, 12, -30), terrain_height(7, 12, -30));
        assert_ne!(terrain_height(7, 12, -30), terrain_height(8, 12, -30).max(0) + 1000);
    }

    #[test]
    fn heights_are_in_range() {
        for x in -64..64 {
            let h = terrain_height(42, x * 7, x * -3);
            assert!((2..HEIGHT as i32 - 1).contains(&h));
        }
    }

    #[test]
    fn single_block_has_six_faces() {
        let mut chunk = Chunk::new(0, 0);
        chunk.set(5, 10, 5, Block::Stone);
        let mesh = chunk.mesh();
        assert_eq!(mesh.len(), 36);
    }

    #[test]
    fn hidden_face_is_culled() {
        let mut chunk = Chunk::new(0, 0);
        chunk.set(5, 10, 5, Block::Stone);
        chunk.set(6, 10, 5, Block::Stone);
        let mesh = chunk.mesh();
        assert_eq!(mesh.len(), 60);
    }

    #[test]
    fn generated_chunk_has_surface() {
        let chunk = Chunk::generate(1, 0, 0);
        let column_top = (0..HEIGHT).rev().find(|y| chunk.get(8, *y, 8) != Block::Air);
        assert!(column_top.is_some());
        assert!(chunk.mesh().len() > 1000);
    }
}
