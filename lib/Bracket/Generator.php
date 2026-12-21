<?php

declare(strict_types=1);

namespace OCA\Tournaments\Bracket;

/**
 * Builds the match graph for a tournament. Pure PHP, no Nextcloud dependencies.
 *
 * A match spec is an array:
 *   key       string   unique within the tournament, used by feeds
 *   bracket   string   W | L | GF | GF2 | P3 | RR
 *   round     int      1-based round within its bracket
 *   position  int      1-based position within its round
 *   stage     float    elimination order (see Standings)
 *   aInit/bInit int|null  participant placed directly in the slot (null = nobody)
 *   aFeed/bFeed array|null  [sourceKey, 'win'|'lose'|'reset'] - slot filled by another match
 *
 * A slot with neither init nor feed is permanently empty: the other side gets a bye.
 * Matches are returned in topological order (every feed points to an earlier match).
 */
final class Generator {
	public const SINGLE = 'single';
	public const DOUBLE = 'double';
	public const ROUND_ROBIN = 'round_robin';

	/**
	 * @param list<int> $participants ids in seed order (index 0 = seed 1)
	 * @param array{third_place?: bool, grand_final_reset?: bool, rr_legs?: int} $options
	 * @return list<array<string,mixed>>
	 */
	public static function generate(string $format, array $participants, array $options = []): array {
		if (count($participants) < 2) {
			throw new \InvalidArgumentException('A tournament needs at least 2 participants');
		}
		return match ($format) {
			self::SINGLE => self::single($participants, (bool)($options['third_place'] ?? false)),
			self::DOUBLE => self::double($participants, (bool)($options['grand_final_reset'] ?? true)),
			self::ROUND_ROBIN => self::roundRobin($participants, (int)($options['rr_legs'] ?? 1)),
			default => throw new \InvalidArgumentException("Unknown format $format"),
		};
	}

	/**
	 * Standard bracket order for $size slots: seed 1 meets seed $size, and seeds 1 and 2
	 * can only meet in the final. Seeds beyond the field are byes, so they always face
	 * the top seeds and only ever appear in round 1.
	 * @return list<int> 1-based seeds, slot order
	 */
	public static function seedOrder(int $size): array {
		$order = [1];
		for ($m = 1; $m < $size; $m *= 2) {
			$next = [];
			foreach ($order as $s) {
				$next[] = $s;
				$next[] = 2 * $m + 1 - $s;
			}
			$order = $next;
		}
		return $order;
	}

	private static function bracketSize(int $n): int {
		$size = 1;
		while ($size < $n) {
			$size *= 2;
		}
		return $size;
	}

	private static function m(string $key, string $bracket, int $round, int $pos, float $stage): array {
		return ['key' => $key, 'bracket' => $bracket, 'round' => $round, 'position' => $pos, 'stage' => $stage,
			'aInit' => null, 'bInit' => null, 'aFeed' => null, 'bFeed' => null];
	}

	/** Winners-bracket rounds shared by single and double elimination. */
	private static function winnersBracket(array $participants, float $stageStep = 1.0): array {
		$n = count($participants);
		$size = self::bracketSize($n);
		$order = self::seedOrder($size);
		$rounds = (int)log($size, 2);
		$out = [];
		for ($i = 1; $i <= $size / 2; $i++) {
			$m = self::m("W1-$i", 'W', 1, $i, 1 * $stageStep);
			$sa = $order[2 * $i - 2];
			$sb = $order[2 * $i - 1];
			$m['aInit'] = $sa <= $n ? $participants[$sa - 1] : null;
			$m['bInit'] = $sb <= $n ? $participants[$sb - 1] : null;
			$out[] = $m;
		}
		for ($r = 2; $r <= $rounds; $r++) {
			for ($i = 1; $i <= $size >> $r; $i++) {
				$m = self::m("W$r-$i", 'W', $r, $i, $r * $stageStep);
				$m['aFeed'] = ['W' . ($r - 1) . '-' . (2 * $i - 1), 'win'];
				$m['bFeed'] = ['W' . ($r - 1) . '-' . (2 * $i), 'win'];
				$out[] = $m;
			}
		}
		return $out;
	}

	private static function single(array $participants, bool $thirdPlace): array {
		$out = self::winnersBracket($participants);
		$rounds = (int)log(self::bracketSize(count($participants)), 2);
		if ($thirdPlace && $rounds >= 2) {
			$sf = $rounds - 1;
			// Sorts between the semifinal losers (stage $sf) and the final (stage $rounds).
			$m = self::m('P3', 'P3', 1, 1, $sf + 0.25);
			$m['aFeed'] = ["W$sf-1", 'lose'];
			$m['bFeed'] = ["W$sf-2", 'lose'];
			// The final stays last in the list.
			array_splice($out, count($out) - 1, 0, [$m]);
		}
		return $out;
	}

	private static function double(array $participants, bool $reset): array {
		$size = self::bracketSize(count($participants));
		$k = (int)log($size, 2);
		$wb = self::winnersBracket($participants);
		$byKey = [];
		foreach ($wb as $m) {
			$byKey[$m['key']] = $m;
		}

		// Losers bracket: rounds 1..2(k-1). Stage = LB round, so later LB exits rank higher.
		$lb = [];
		if ($k >= 2) {
			for ($i = 1; $i <= $size / 4; $i++) {
				$m = self::m("L1-$i", 'L', 1, $i, 1);
				$m['aFeed'] = ['W1-' . (2 * $i - 1), 'lose'];
				$m['bFeed'] = ['W1-' . (2 * $i), 'lose'];
				$lb[1][] = $m;
			}
			for ($j = 1; $j <= $k - 1; $j++) {
				// Drop-in round 2j: LB survivors meet losers of WB round j+1.
				$r = 2 * $j;
				$count = $size >> ($j + 1);
				for ($i = 1; $i <= $count; $i++) {
					$m = self::m("L$r-$i", 'L', $r, $i, $r);
					$m['aFeed'] = ['L' . ($r - 1) . "-$i", 'win'];
					// Reverse the drop order on alternate rounds so early rematches are avoided.
					$src = ($j % 2 === 1) ? $count + 1 - $i : $i;
					$m['bFeed'] = ['W' . ($j + 1) . "-$src", 'lose'];
					$lb[$r][] = $m;
				}
				if ($j < $k - 1) {
					// Minor round 2j+1: LB survivors play each other.
					$r2 = $r + 1;
					for ($i = 1; $i <= $count / 2; $i++) {
						$m = self::m("L$r2-$i", 'L', $r2, $i, $r2);
						$m['aFeed'] = ["L$r-" . (2 * $i - 1), 'win'];
						$m['bFeed'] = ["L$r-" . (2 * $i), 'win'];
						$lb[$r2][] = $m;
					}
				}
			}
		}

		// Interleave so feeds always point backwards: WB r1, LB1, WB r2, LB2, LB3, WB r3, LB4, LB5, ...
		$out = [];
		$wbRound = fn (int $r) => array_values(array_filter($wb, fn ($m) => $m['round'] === $r));
		$out = array_merge($out, $wbRound(1));
		if ($k >= 2) {
			$out = array_merge($out, $lb[1]);
		}
		for ($j = 1; $j <= $k - 1; $j++) {
			$out = array_merge($out, $wbRound($j + 1), $lb[2 * $j]);
			if (isset($lb[2 * $j + 1])) {
				$out = array_merge($out, $lb[2 * $j + 1]);
			}
		}

		$lbFinal = $k >= 2 ? ['L' . (2 * ($k - 1)) . '-1', 'win'] : ['W1-1', 'lose'];
		$gf = self::m('GF', 'GF', 1, 1, 1000);
		$gf['aFeed'] = ["W$k-1", 'win'];
		$gf['bFeed'] = $lbFinal;
		$out[] = $gf;
		if ($reset) {
			$gf2 = self::m('GF2', 'GF2', 1, 1, 1001);
			$gf2['aFeed'] = ['GF', 'reset'];
			$gf2['bFeed'] = ['GF', 'reset'];
			$out[] = $gf2;
		}
		// WB matches never eliminate in double elimination: their losers drop to LB.
		foreach ($out as &$m) {
			if ($m['bracket'] === 'W') {
				$m['stage'] = 0;
			}
		}
		return $out;
	}

	private static function roundRobin(array $participants, int $legs): array {
		$arr = array_values($participants);
		if (count($arr) % 2 === 1) {
			$arr[] = null; // phantom: whoever draws it sits out that round
		}
		$m = count($arr);
		$rounds = $m - 1;
		$out = [];
		$pairings = [];
		for ($r = 0; $r < $rounds; $r++) {
			$round = [];
			for ($i = 0; $i < $m / 2; $i++) {
				$a = $arr[$i];
				$b = $arr[$m - 1 - $i];
				if ($i === 0 && $r % 2 === 1) {
					[$a, $b] = [$b, $a]; // alternate sides for the fixed participant
				}
				$round[] = [$a, $b];
			}
			$pairings[] = $round;
			// Rotate everyone except index 0.
			$last = array_pop($arr);
			array_splice($arr, 1, 0, [$last]);
		}
		$legs = max(1, min(2, $legs));
		$roundNo = 0;
		for ($leg = 1; $leg <= $legs; $leg++) {
			foreach ($pairings as $round) {
				$roundNo++;
				$pos = 0;
				foreach ($round as [$a, $b]) {
					if ($leg === 2) {
						[$a, $b] = [$b, $a];
					}
					// Keep the bye on side B so the sitting-out participant reads first.
					if ($a === null) {
						[$a, $b] = [$b, $a];
					}
					$pos++;
					$x = self::m("R$roundNo-$pos", 'RR', $roundNo, $pos, 0);
					$x['aInit'] = $a;
					$x['bInit'] = $b;
					$out[] = $x;
				}
			}
		}
		return $out;
	}
}
