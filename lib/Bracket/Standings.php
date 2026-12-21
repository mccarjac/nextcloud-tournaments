<?php

declare(strict_types=1);

namespace OCA\Tournaments\Bracket;

final class Standings {
	/**
	 * Round-robin table. Ranking: points, then point difference, then points scored,
	 * then head-to-head points among the tied participants. Ties that survive share a rank.
	 *
	 * @param list<int> $participants
	 * @param array{win?:int, draw?:int, loss?:int} $points
	 * @return list<array{id:int, rank:int, played:int, won:int, drawn:int, lost:int, for:int, against:int, diff:int, points:int, byes:int}>
	 */
	public static function roundRobin(array $participants, array $matches, array $resolved, array $points = []): array {
		$pw = $points['win'] ?? 3;
		$pd = $points['draw'] ?? 1;
		$pl = $points['loss'] ?? 0;
		$rows = [];
		foreach ($participants as $id) {
			$rows[$id] = ['id' => $id, 'rank' => 0, 'played' => 0, 'won' => 0, 'drawn' => 0, 'lost' => 0,
				'for' => 0, 'against' => 0, 'diff' => 0, 'points' => 0, 'byes' => 0];
		}
		$h2h = []; // [a][b] = points a earned against b
		foreach ($matches as $m) {
			$r = $resolved[$m['key']];
			if ($r['status'] === Engine::STATUS_BYE && isset($rows[$r['winner']])) {
				$rows[$r['winner']]['byes']++;
				continue;
			}
			if ($r['status'] !== Engine::STATUS_DONE) {
				continue;
			}
			$a = $r['a'];
			$b = $r['b'];
			$sa = (int)$m['scoreA'];
			$sb = (int)$m['scoreB'];
			foreach ([[$a, $b, $sa, $sb], [$b, $a, $sb, $sa]] as [$x, $y, $sx, $sy]) {
				if (!isset($rows[$x])) {
					continue;
				}
				$row = &$rows[$x];
				$row['played']++;
				$row['for'] += $sx;
				$row['against'] += $sy;
				$earned = $sx > $sy ? $pw : ($sx === $sy ? $pd : $pl);
				$row[$sx > $sy ? 'won' : ($sx === $sy ? 'drawn' : 'lost')]++;
				$row['points'] += $earned;
				$h2h[$x][$y] = ($h2h[$x][$y] ?? 0) + $earned;
				unset($row);
			}
		}
		foreach ($rows as &$row) {
			$row['diff'] = $row['for'] - $row['against'];
		}
		unset($row);

		$key = fn (array $r) => [$r['points'], $r['diff'], $r['for']];
		$list = array_values($rows);
		usort($list, fn ($x, $y) => $key($y) <=> $key($x));

		// Break remaining ties with head-to-head points inside each tied group.
		$out = [];
		$i = 0;
		while ($i < count($list)) {
			$j = $i;
			while ($j + 1 < count($list) && $key($list[$j + 1]) === $key($list[$i])) {
				$j++;
			}
			$group = array_slice($list, $i, $j - $i + 1);
			if (count($group) > 1) {
				$ids = array_column($group, 'id');
				$mini = [];
				foreach ($ids as $x) {
					$mini[$x] = 0;
					foreach ($ids as $y) {
						$mini[$x] += $h2h[$x][$y] ?? 0;
					}
				}
				usort($group, fn ($x, $y) => $mini[$y['id']] <=> $mini[$x['id']]);
				$prev = null;
				foreach ($group as $n => $row) {
					$row['rank'] = ($prev !== null && $mini[$row['id']] === $mini[$prev['id']]) ? $prev['rank'] : $i + $n + 1;
					$out[] = $row;
					$prev = $row;
				}
			} else {
				$group[0]['rank'] = $i + 1;
				$out[] = $group[0];
			}
			$i = $j + 1;
		}
		return $out;
	}

	/**
	 * Elimination placings. A participant's placing comes from the stage of their last
	 * eliminating loss: later exits rank higher, equal stages share a rank, and anyone still
	 * in the running has rank null.
	 *
	 * @param list<int> $participants
	 * @return list<array{id:int, rank:?int, wins:int, losses:int}>
	 */
	public static function elimination(array $participants, array $matches, array $resolved): array {
		$stage = [];
		$wins = array_fill_keys($participants, 0);
		$losses = array_fill_keys($participants, 0);
		foreach ($matches as $m) {
			$r = $resolved[$m['key']];
			if ($r['status'] !== Engine::STATUS_DONE) {
				continue;
			}
			$wins[$r['winner']] = ($wins[$r['winner']] ?? 0) + 1;
			$losses[$r['loser']] = ($losses[$r['loser']] ?? 0) + 1;
			$st = (float)$m['stage'];
			if ($st > 0) { // stage 0 = winners bracket of double elimination: not an exit
				$stage[$r['loser']] = max($stage[$r['loser']] ?? 0, $st);
			}
			if ($m['bracket'] === 'P3') {
				// Third-place winner finishes just above the third-place loser.
				$stage[$r['winner']] = max($stage[$r['winner']] ?? 0, $st + 0.25);
			}
		}
		// In double elimination the grand final only eliminates the side that is out of lives.
		if (isset($resolved['GF']) && $resolved['GF']['status'] === Engine::STATUS_DONE
			&& isset($resolved['GF2']) && $resolved['GF2']['status'] !== Engine::STATUS_VOID) {
			$gf = $resolved['GF'];
			if ($resolved['GF2']['status'] !== Engine::STATUS_DONE) {
				unset($stage[$gf['loser']]); // the WB champion still has a life
			}
		}

		$finished = Engine::isFinished($matches, $resolved);
		$champion = $finished ? Engine::champion($matches, $resolved) : Engine::PENDING;
		$out = [];
		foreach ($participants as $id) {
			$out[] = ['id' => $id, 'stage' => $id === $champion ? INF : ($stage[$id] ?? null),
				'wins' => $wins[$id] ?? 0, 'losses' => $losses[$id] ?? 0];
		}
		foreach ($out as &$row) {
			if ($row['stage'] === null) {
				$row['rank'] = null; // still in
				continue;
			}
			$better = 0;
			foreach ($out as $other) {
				if ($other['stage'] === null || $other['stage'] > $row['stage']) {
					$better++;
				}
			}
			$row['rank'] = $better + 1;
		}
		unset($row);
		usort($out, fn ($x, $y) => [$x['rank'] === null ? 0 : 1, $x['rank']] <=> [$y['rank'] === null ? 0 : 1, $y['rank']]);
		return array_map(fn ($r) => ['id' => $r['id'], 'rank' => $r['rank'], 'wins' => $r['wins'], 'losses' => $r['losses']], $out);
	}
}
