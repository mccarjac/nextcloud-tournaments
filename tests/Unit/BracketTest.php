<?php

declare(strict_types=1);

namespace OCA\Tournaments\Tests\Unit;

use OCA\Tournaments\Bracket\Engine;
use OCA\Tournaments\Bracket\Generator;
use OCA\Tournaments\Bracket\Standings;
use PHPUnit\Framework\Attributes\DataProvider;
use PHPUnit\Framework\TestCase;

final class BracketTest extends TestCase {
	/** Plays every ready match until the tournament is finished. $pick(a, b, match) returns [scoreA, scoreB]. */
	private static function play(array $matches, callable $pick): array {
		for ($guard = 0; $guard < 1000; $guard++) {
			$res = Engine::resolve($matches);
			$progress = false;
			foreach ($matches as &$m) {
				$r = $res[$m['key']];
				if ($r['status'] === Engine::STATUS_READY) {
					[$m['scoreA'], $m['scoreB']] = $pick($r['a'], $r['b'], $m);
					$progress = true;
					break;
				}
			}
			unset($m);
			if (!$progress) {
				return [$matches, $res];
			}
		}
		self::fail('tournament did not finish');
	}

	/** Lower id (= better seed) always wins. */
	private static function favourites(int $a, int $b): array {
		return $a < $b ? [2, 1] : [1, 2];
	}

	private static function countStatus(array $res, string $status): int {
		return count(array_filter($res, fn ($r) => $r['status'] === $status));
	}

	public static function sizes(): array {
		return array_map(fn ($n) => [$n], range(2, 17));
	}

	public function testSeedOrder(): void {
		$this->assertSame([1, 8, 4, 5, 2, 7, 3, 6], Generator::seedOrder(8));
	}

	#[DataProvider('sizes')]
	public function testSingleElimination(int $n): void {
		$p = range(1, $n);
		$matches = Generator::generate('single', $p);
		[$matches, $res] = self::play($matches, self::favourites(...));

		$this->assertTrue(Engine::isFinished($matches, $res));
		$this->assertSame($n - 1, self::countStatus($res, Engine::STATUS_DONE), 'n-1 matches played');
		$this->assertSame(1, Engine::champion($matches, $res));

		// Byes only in round 1, and they go to the top seeds.
		$byes = [];
		foreach ($matches as $m) {
			if ($res[$m['key']]['status'] === Engine::STATUS_BYE) {
				$this->assertSame(1, $m['round']);
				$byes[] = $res[$m['key']]['winner'];
			}
		}
		sort($byes);
		$size = 2 ** (int)ceil(log($n, 2));
		$this->assertSame($size - $n === 0 ? [] : range(1, $size - $n), $byes);

		// Every participant plays at least one real match, or advanced by a bye.
		$seen = [];
		foreach ($res as $r) {
			foreach ([$r['a'], $r['b']] as $x) {
				if ($x > 0) {
					$seen[$x] = true;
				}
			}
		}
		$this->assertCount($n, $seen);

		$st = Standings::elimination($p, $matches, $res);
		$this->assertSame(1, $st[0]['id']);
		$this->assertSame(1, $st[0]['rank']);
		if ($n >= 2) {
			$this->assertSame(2, $st[1]['rank']);
		}
	}

	#[DataProvider('sizes')]
	public function testSingleEliminationThirdPlace(int $n): void {
		$p = range(1, $n);
		$matches = Generator::generate('single', $p, ['third_place' => true]);
		[$matches, $res] = self::play($matches, self::favourites(...));
		$this->assertTrue(Engine::isFinished($matches, $res));
		$st = Standings::elimination($p, $matches, $res);
		$ranks = array_column($st, 'rank', 'id');
		$this->assertSame(1, $ranks[1]);
		if ($n >= 2) {
			$this->assertSame(2, $ranks[2]);
		}
		if ($n >= 4) {
			$this->assertSame(3, $ranks[3]);
			$this->assertSame(4, $ranks[4]);
		}
		if ($n === 3) {
			// One semifinal is a bye, so the third-place match is a bye for seed 3.
			$this->assertSame(Engine::STATUS_BYE, $res['P3']['status']);
			$this->assertSame(3, $ranks[3]);
		}
	}

	#[DataProvider('sizes')]
	public function testDoubleElimination(int $n): void {
		$p = range(1, $n);
		foreach ([true, false] as $reset) {
			$matches = Generator::generate('double', $p, ['grand_final_reset' => $reset]);
			// Favourites win: the WB champion takes the first final, so no reset.
			[$m1, $res] = self::play($matches, self::favourites(...));
			$this->assertTrue(Engine::isFinished($m1, $res), "n=$n finished");
			$this->assertSame(2 * $n - 2, self::countStatus($res, Engine::STATUS_DONE), "n=$n 2n-2 matches");
			$this->assertSame(1, Engine::champion($m1, $res));

			// Everyone except the champion loses exactly twice, the champion at most once.
			$losses = [];
			foreach ($res as $r) {
				if ($r['status'] === Engine::STATUS_DONE) {
					$losses[$r['loser']] = ($losses[$r['loser']] ?? 0) + 1;
				}
			}
			foreach ($p as $id) {
				$this->assertSame($id === 1 ? 0 : 2, $losses[$id] ?? 0, "n=$n participant $id losses");
			}
			$st = array_column(Standings::elimination($p, $m1, $res), 'rank', 'id');
			$this->assertSame(1, $st[1]);
			$this->assertSame(2, $st[2]);
		}

		// Losers-bracket side wins the first final: a reset is played (2n-1 matches).
		$matches = Generator::generate('double', $p, ['grand_final_reset' => true]);
		[$m2, $res] = self::play($matches, function (int $a, int $b, array $m) {
			if ($m['bracket'] === 'GF') {
				return [0, 1]; // b = losers-bracket champion
			}
			if ($m['bracket'] === 'GF2') {
				return [0, 1]; // and wins again
			}
			return self::favourites($a, $b);
		});
		$this->assertTrue(Engine::isFinished($m2, $res));
		$this->assertSame(2 * $n - 1, self::countStatus($res, Engine::STATUS_DONE), "n=$n with reset");
		$this->assertSame($res['GF']['b'], Engine::champion($m2, $res));
		$st = array_column(Standings::elimination($p, $m2, $res), 'rank', 'id');
		$this->assertSame(1, $st[$res['GF']['b']]);
		$this->assertSame(2, $st[$res['GF']['a']]);
	}

	#[DataProvider('sizes')]
	public function testRoundRobin(int $n): void {
		$p = range(1, $n);
		foreach ([1, 2] as $legs) {
			$matches = Generator::generate('round_robin', $p, ['rr_legs' => $legs]);
			[$matches, $res] = self::play($matches, self::favourites(...));
			$pairs = [];
			$byes = array_fill_keys($p, 0);
			$perRound = [];
			foreach ($matches as $m) {
				$r = $res[$m['key']];
				if ($r['status'] === Engine::STATUS_BYE) {
					$byes[$r['winner']]++;
					$perRound[$m['round']][] = $r['winner'];
					continue;
				}
				$this->assertSame(Engine::STATUS_DONE, $r['status']);
				$k = min($r['a'], $r['b']) . '-' . max($r['a'], $r['b']);
				$pairs[$k] = ($pairs[$k] ?? 0) + 1;
				$perRound[$m['round']][] = $r['a'];
				$perRound[$m['round']][] = $r['b'];
			}
			$this->assertCount($n * ($n - 1) / 2, $pairs, "n=$n every pair meets");
			foreach ($pairs as $k => $c) {
				$this->assertSame($legs, $c, "n=$n pair $k meets once per leg");
			}
			foreach ($byes as $id => $c) {
				$this->assertSame($n % 2 === 1 ? $legs : 0, $c, "n=$n participant $id byes");
			}
			foreach ($perRound as $round => $ids) {
				$this->assertSame(count($ids), count(array_unique($ids)), "n=$n round $round: nobody plays twice");
			}
			$st = Standings::roundRobin($p, $matches, $res);
			$this->assertSame(1, $st[0]['id']);
			$this->assertSame($n, $st[$n - 1]['id']);
			$this->assertSame(3 * ($n - 1) * $legs, $st[0]['points']);
		}
	}

	public function testRoundRobinTiebreakers(): void {
		// 3 players, all draws except 1 beats 2: 1 > 3 > 2 on points.
		$matches = Generator::generate('round_robin', [1, 2, 3]);
		[$matches, $res] = self::play($matches, function (int $a, int $b) {
			if ([$a, $b] === [1, 2] || [$a, $b] === [2, 1]) {
				return $a === 1 ? [2, 0] : [0, 2];
			}
			return [1, 1];
		});
		$st = Standings::roundRobin([1, 2, 3], $matches, $res);
		$this->assertSame([1, 3, 2], array_column($st, 'id'));
		$this->assertSame([4, 2, 1], array_column($st, 'points'));
	}

	public function testHeadToHeadBreaksTie(): void {
		// 1 and 2 finish level on points, difference and points scored; 2 won their meeting.
		$matches = Generator::generate('round_robin', [1, 2, 3, 4]);
		[$matches, $res] = self::play($matches, function (int $a, int $b) {
			$score = [
				'1-2' => [1, 2], '1-3' => [2, 1], '1-4' => [2, 0],
				'2-3' => [0, 1], '2-4' => [3, 1], '3-4' => [0, 1],
			];
			$k = min($a, $b) . '-' . max($a, $b);
			[$x, $y] = $score[$k];
			return $a < $b ? [$x, $y] : [$y, $x];
		});
		$st = Standings::roundRobin([1, 2, 3, 4], $matches, $res);
		$byId = array_column($st, null, 'id');
		$this->assertSame($byId[1]['points'], $byId[2]['points']);
		$this->assertLessThan($byId[1]['rank'], $byId[2]['rank']);
	}

	public function testCorrectionCascades(): void {
		$p = range(1, 4);
		$matches = Generator::generate('single', $p);
		[$matches, $res] = self::play($matches, self::favourites(...));
		$before = array_map(fn ($r) => ['a' => $r['a'], 'b' => $r['b']], $res);
		$this->assertSame(1, Engine::champion($matches, $res));

		// Seed 4 actually beat seed 1 in round 1: the final now has different players.
		foreach ($matches as &$m) {
			if ($m['key'] === 'W1-1') {
				$m['scoreA'] = 0;
				$m['scoreB'] = 3;
			}
		}
		unset($m);
		$after = Engine::resolve($matches);
		$this->assertSame(['W2-1'], Engine::conflicts($matches, $after, $before));

		// Clearing the conflicting final makes the state consistent again.
		foreach ($matches as &$m) {
			if ($m['key'] === 'W2-1') {
				$m['scoreA'] = $m['scoreB'] = null;
			}
		}
		unset($m);
		$after = Engine::resolve($matches);
		$this->assertSame([], Engine::conflicts($matches, $after, $before));
		$this->assertSame(Engine::STATUS_READY, $after['W2-1']['status']);
		$this->assertSame(4, $after['W2-1']['a']);
	}

	public function testValidateScore(): void {
		Engine::validateScore('RR', 2, 2);
		$this->expectException(\InvalidArgumentException::class);
		Engine::validateScore('W', 2, 2);
	}
}
