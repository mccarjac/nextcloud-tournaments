<?php

declare(strict_types=1);

namespace OCA\Tournaments\Bracket;

/**
 * Resolves who plays in each match from the match graph plus the reported scores.
 *
 * It recomputes everything from scratch each time (fields are small), which keeps byes,
 * corrections and cascades consistent without incremental bookkeeping.
 *
 * Slot values: a participant id (> 0), PENDING (not decided yet) or EMPTY (never filled).
 */
final class Engine {
	public const PENDING = 0;
	public const EMPTY = -1;

	public const STATUS_PENDING = 'pending'; // waiting on an earlier match
	public const STATUS_READY = 'ready';     // both sides known, no result yet
	public const STATUS_DONE = 'done';
	public const STATUS_BYE = 'bye';         // one side empty: the other advances
	public const STATUS_VOID = 'void';       // both sides empty, or a reset that isn't needed

	/**
	 * @param list<array<string,mixed>> $matches specs from Generator, plus optional
	 *        scoreA/scoreB (int|null). Must be in topological order.
	 * @return array<string, array{a:int, b:int, status:string, winner:int, loser:int, draw:bool}>
	 *         keyed by match key. winner/loser use the same slot values.
	 */
	public static function resolve(array $matches): array {
		$res = [];
		foreach ($matches as $m) {
			$a = self::slot($m['aInit'] ?? null, $m['aFeed'] ?? null, $res);
			$b = self::slot($m['bInit'] ?? null, $m['bFeed'] ?? null, $res);
			$res[$m['key']] = self::decide($m, $a, $b, $res);
		}
		return $res;
	}

	private static function slot(?int $init, ?array $feed, array $res): int {
		if ($feed === null) {
			return $init ?? self::EMPTY;
		}
		[$src, $type] = $feed;
		if (!isset($res[$src])) {
			throw new \LogicException("Match feed $src is not earlier in the list");
		}
		$s = $res[$src];
		return match ($type) {
			'win' => $s['winner'],
			'lose' => $s['loser'],
			'reset' => self::PENDING, // resolved in decide()
			default => throw new \LogicException("Unknown feed type $type"),
		};
	}

	private static function decide(array $m, int $a, int $b, array $res): array {
		$out = ['a' => $a, 'b' => $b, 'status' => self::STATUS_PENDING,
			'winner' => self::PENDING, 'loser' => self::PENDING, 'draw' => false];

		if (($m['aFeed'][1] ?? null) === 'reset') {
			// Grand-final reset: played only when the losers-bracket side (b) won the first final.
			$gf = $res[$m['aFeed'][0]];
			if ($gf['status'] === self::STATUS_PENDING || $gf['status'] === self::STATUS_READY) {
				return $out;
			}
			if ($gf['status'] !== self::STATUS_DONE || $gf['winner'] === $gf['a']) {
				return ['a' => self::EMPTY, 'b' => self::EMPTY, 'status' => self::STATUS_VOID,
					'winner' => self::EMPTY, 'loser' => self::EMPTY, 'draw' => false];
			}
			$a = $gf['a'];
			$b = $gf['b'];
			$out['a'] = $a;
			$out['b'] = $b;
		}

		if ($a === self::EMPTY && $b === self::EMPTY) {
			return ['a' => $a, 'b' => $b, 'status' => self::STATUS_VOID,
				'winner' => self::EMPTY, 'loser' => self::EMPTY, 'draw' => false];
		}
		if ($a === self::EMPTY || $b === self::EMPTY) {
			$other = $a === self::EMPTY ? $b : $a;
			// A bye produces no loser. Its winner is known once the other side is.
			return ['a' => $a, 'b' => $b, 'status' => $other === self::PENDING ? self::STATUS_PENDING : self::STATUS_BYE,
				'winner' => $other, 'loser' => self::EMPTY, 'draw' => false];
		}
		if ($a === self::PENDING || $b === self::PENDING) {
			return $out;
		}

		$sa = $m['scoreA'] ?? null;
		$sb = $m['scoreB'] ?? null;
		if ($sa === null || $sb === null) {
			$out['status'] = self::STATUS_READY;
			return $out;
		}
		$out['status'] = self::STATUS_DONE;
		if ($sa === $sb) {
			// Only round robin allows draws (validated by Engine::validateScore).
			$out['draw'] = true;
			$out['winner'] = self::EMPTY;
			$out['loser'] = self::EMPTY;
		} elseif ($sa > $sb) {
			$out['winner'] = $a;
			$out['loser'] = $b;
		} else {
			$out['winner'] = $b;
			$out['loser'] = $a;
		}
		return $out;
	}

	/**
	 * Matches that hold a score but whose participants changed (or that can no longer be
	 * played). Their scores must be cleared before the new state is valid.
	 *
	 * @param array<string, array{a:int,b:int}> $previous participants as stored before the change
	 * @return list<string> match keys
	 */
	public static function conflicts(array $matches, array $resolved, array $previous): array {
		$keys = [];
		foreach ($matches as $m) {
			if (($m['scoreA'] ?? null) === null) {
				continue;
			}
			$r = $resolved[$m['key']];
			$p = $previous[$m['key']] ?? null;
			$changed = $p !== null && ($p['a'] !== $r['a'] || $p['b'] !== $r['b']);
			$unplayable = !in_array($r['status'], [self::STATUS_DONE, self::STATUS_READY], true);
			if ($changed || $unplayable) {
				$keys[] = $m['key'];
			}
		}
		return $keys;
	}

	public static function validateScore(string $bracket, int $a, int $b): void {
		if ($a < 0 || $b < 0) {
			throw new \InvalidArgumentException('Scores cannot be negative');
		}
		if ($a === $b && $bracket !== 'RR') {
			throw new \InvalidArgumentException('Elimination matches need a winner: scores cannot be equal');
		}
	}

	/**
	 * The tournament champion, PENDING while undecided. For round robin use Standings.
	 */
	public static function champion(array $matches, array $resolved): int {
		$last = end($matches);
		if ($last === false) {
			return self::PENDING;
		}
		$r = $resolved[$last['key']];
		if ($last['bracket'] === 'GF2' && $r['status'] === self::STATUS_VOID) {
			$r = $resolved['GF'];
		}
		return $r['winner'];
	}

	public static function isFinished(array $matches, array $resolved): bool {
		foreach ($matches as $m) {
			$s = $resolved[$m['key']]['status'];
			if ($s === self::STATUS_PENDING || $s === self::STATUS_READY) {
				return false;
			}
		}
		return true;
	}
}
