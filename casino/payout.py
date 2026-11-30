"""Exact slot machine return over every reel stop. Keep in sync with Slots.java. Run: python3 casino/payout.py"""
STRIP = [0, 1, 2, 0, 3, 1, 0, 4, 1, 2, 0, 3, 1, 5, 2, 0, 1, 3, 0, 2, 1, 4, 0, 3, 1, 2, 0, 5, 1, 4, 2, 3]
TRIPLE, TWO_CHERRIES = [6, 12, 25, 40, 120, 250], 3
LINES = [(1, 1, 1), (0, 0, 0), (2, 2, 2), (0, 1, 2), (2, 1, 0)]
N = len(STRIP)
total = hits = 0
for a in range(N):
    for b in range(N):
        for c in range(N):
            win = 0
            for l in LINES:
                s = [STRIP[(a + l[0]) % N], STRIP[(b + l[1]) % N], STRIP[(c + l[2]) % N]]
                win += TRIPLE[s[0]] if s[0] == s[1] == s[2] else TWO_CHERRIES if s[0] == s[1] == 0 else 0
            total += win
            hits += win > 0
rtp = total / N ** 3 / len(LINES)
print(f"return {rtp:.4f} (+0.02 to jackpot), hit rate {hits / N ** 3:.3f}")
assert 0.85 < rtp < 0.95, "house edge out of range"
