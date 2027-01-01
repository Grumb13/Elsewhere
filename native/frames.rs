//! Frame pacing at the source. Same rules and field order as FrameStats.kt; no allocation per frame.
const BUCKETS: usize = 1001; // whole ms, the last one holds 1000 ms or more
const TOP: usize = 5;
pub const FIELDS: usize = 18 + 3 * TOP;

pub struct Frames {
    gaps: [u32; BUCKETS],
    delays: [u32; BUCKETS],
    count: i64,
    first: i64,
    last: i64,
    worst: i64,
    made: i64,
    made_gaps: i64,
    made_over50: i64,
    made_worst: i64,
    delay_count: i64,
    delay_worst: i64,
    top: [[i64; 3]; TOP], // gap ms, arrival ns, producer gap ms (-1 unknown); longest first
    top_count: usize,
}

impl Frames {
    pub const fn new() -> Self {
        Frames {
            gaps: [0; BUCKETS], delays: [0; BUCKETS], count: 0, first: 0, last: 0, worst: 0,
            made: 0, made_gaps: 0, made_over50: 0, made_worst: 0, delay_count: 0, delay_worst: 0,
            top: [[0; 3]; TOP], top_count: 0,
        }
    }

    /// A frame arrived at `now`; the producer stamped it `made` (0 = unknown). Both in ns.
    pub fn add(&mut self, now: i64, made: i64) {
        let mut made_gap = -1;
        if made > 0 {
            if self.made > 0 && made > self.made {
                made_gap = (made - self.made) / 1_000_000;
                self.made_gaps += 1;
                self.made_over50 += i64::from(made_gap > 50);
                self.made_worst = self.made_worst.max(made_gap);
            }
            self.made = made;
            let delay = now.wrapping_sub(made);
            if (0..=60_000_000_000).contains(&delay) {
                let d = delay / 1_000_000;
                self.delays[d.min(1000) as usize] += 1;
                self.delay_count += 1;
                self.delay_worst = self.delay_worst.max(d);
            }
        }
        if self.count > 0 {
            let gap = now.wrapping_sub(self.last) / 1_000_000;
            if gap < 0 { return }
            self.gaps[gap.min(1000) as usize] += 1;
            self.worst = self.worst.max(gap);
            if gap > 50 { self.note([gap, now, made_gap]) }
        } else {
            self.first = now;
        }
        self.last = now;
        self.count += 1;
    }

    fn note(&mut self, entry: [i64; 3]) {
        let mut i = if self.top_count < TOP {
            self.top_count += 1;
            self.top_count - 1
        } else if entry[0] > self.top[TOP - 1][0] {
            TOP - 1
        } else {
            return;
        };
        while i > 0 && self.top[i - 1][0] < entry[0] {
            self.top[i] = self.top[i - 1];
            i -= 1;
        }
        self.top[i] = entry;
    }

    pub fn snapshot(&self) -> [i64; FIELDS] {
        let n = (self.count - 1).max(0);
        let typical = percentile(&self.gaps, n, 50);
        let limit = (typical * 2).max(4);
        let over = |ms: i64| self.gaps.iter().skip(ms as usize + 1).map(|&v| i64::from(v)).sum::<i64>();
        let mut out = [0; FIELDS];
        out[..18].copy_from_slice(&[
            self.count, self.first, self.last,
            typical, percentile(&self.gaps, n, 95), percentile(&self.gaps, n, 99),
            limit, over(limit), over(50), self.worst,
            self.made_gaps, self.made_over50, self.made_worst,
            self.delay_count, percentile(&self.delays, self.delay_count, 50),
            percentile(&self.delays, self.delay_count, 95), self.delay_worst,
            self.top_count as i64,
        ]);
        for (slot, entry) in out[18..].as_chunks_mut::<3>().0.iter_mut().zip(&self.top[..self.top_count]) {
            *slot = *entry;
        }
        out
    }
}

fn percentile(hist: &[u32; BUCKETS], total: i64, p: i64) -> i64 {
    let target = (total * p + 99) / 100;
    let mut seen = 0;
    for (ms, &v) in hist.iter().enumerate() {
        seen += i64::from(v);
        if seen >= target { return ms as i64 }
    }
    1000
}

#[cfg(test)]
mod tests {
    use super::*;
    const MS: i64 = 1_000_000;

    #[test]
    fn empty_and_single() {
        let mut f = Frames::new();
        assert_eq!(f.snapshot()[0], 0);
        f.add(5 * MS, 0);
        let s = f.snapshot();
        assert_eq!((s[0], s[1], s[2], s[3], s[17]), (1, 5 * MS, 5 * MS, 0, 0));
    }

    #[test]
    fn keeps_five_longest_in_order() {
        let mut f = Frames::new();
        let mut t = MS;
        f.add(t, 0);
        for g in [60, 900, 70, 300, 55, 80, 120, 40, 2000] {
            t += g * MS;
            f.add(t, 0);
        }
        let s = f.snapshot();
        let top: Vec<i64> = s[18..].chunks(3).map(|e| e[0]).collect();
        assert_eq!(top, [2000, 900, 300, 120, 80]);
        assert_eq!((s[9], s[8], s[17]), (2000, 8, 5));
    }

    #[test]
    fn hostile_clocks_do_not_panic() {
        let mut f = Frames::new();
        for t in [0, i64::MAX, i64::MIN, -1, 1] {
            for m in [0, i64::MAX, i64::MIN, 1] { f.add(t, m) }
        }
        f.snapshot();
    }
}
