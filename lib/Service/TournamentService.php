<?php

declare(strict_types=1);

namespace OCA\Tournaments\Service;

use OCA\Tournaments\Bracket\Engine;
use OCA\Tournaments\Bracket\Generator;
use OCA\Tournaments\Bracket\Standings;
use OCA\Tournaments\Db\MatchMapper;
use OCA\Tournaments\Db\MatchRow;
use OCA\Tournaments\Db\Participant;
use OCA\Tournaments\Db\ParticipantMapper;
use OCA\Tournaments\Db\Share;
use OCA\Tournaments\Db\ShareMapper;
use OCA\Tournaments\Db\Tournament;
use OCA\Tournaments\Db\TournamentMapper;
use OCP\AppFramework\Db\DoesNotExistException;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\IDBConnection;
use OCP\IGroupManager;
use OCP\IUserManager;
use OCP\Security\ISecureRandom;

class TournamentService {
	private const FORMATS = [Generator::SINGLE, Generator::DOUBLE, Generator::ROUND_ROBIN];

	public function __construct(
		private TournamentMapper $tournaments,
		private ParticipantMapper $participants,
		private MatchMapper $matches,
		private ShareMapper $shares,
		private PermissionService $perm,
		private DirectoryService $directory,
		private IUserManager $users,
		private IGroupManager $groups,
		private IDBConnection $db,
		private ISecureRandom $random,
		private ITimeFactory $time,
	) {
	}

	// ---- loading ----------------------------------------------------------------

	public function get(int $id, ?string $uid, int $needed = PermissionService::VIEW): Tournament {
		try {
			$t = $this->tournaments->find($id);
		} catch (DoesNotExistException) {
			throw new NotFound('Tournament not found');
		}
		$this->perm->require($t, $uid, $needed);
		return $t;
	}

	public function getByToken(string $token): Tournament {
		try {
			return $this->tournaments->findByToken($token);
		} catch (DoesNotExistException) {
			throw new NotFound('Tournament not found');
		}
	}

	/** @return list<array<string,mixed>> */
	public function listFor(string $uid): array {
		$groupIds = $this->groups->getUserGroupIds($this->users->get($uid));
		$owned = $this->tournaments->findOwnedBy($uid);
		$shared = $this->tournaments->findIds($this->shares->tournamentIdsFor($uid, $groupIds));
		$out = [];
		foreach ([...$owned, ...$shared] as $t) {
			if (isset($out[$t->getId()])) {
				continue;
			}
			$out[$t->getId()] = $this->summary($t, $this->perm->level($t, $uid));
		}
		return array_values($out);
	}

	private function summary(Tournament $t, int $level): array {
		return [
			'id' => $t->getId(),
			'name' => $t->getName(),
			'format' => $t->getFormat(),
			'status' => $t->getStatus(),
			'owner' => $t->getOwner(),
			'ownerName' => $this->users->getDisplayName($t->getOwner()) ?? $t->getOwner(),
			'permission' => PermissionService::name($level),
			'updatedAt' => $t->getUpdatedAt(),
		];
	}

	/** Everything the UI needs to draw one tournament. */
	public function view(Tournament $t, int $level, bool $public = false): array {
		$participants = $this->participants->findByTournament($t->getId());
		$rows = $this->matches->findByTournament($t->getId());
		$specs = array_map(fn (MatchRow $r) => $r->toSpec(), $rows);
		$resolved = $specs ? Engine::resolve($specs) : [];
		$ids = array_map(fn (Participant $p) => $p->getId(), $participants);
		$opts = $t->getOptionsArray();

		$standings = [];
		$champion = null;
		if ($specs) {
			if ($t->getFormat() === Generator::ROUND_ROBIN) {
				$standings = Standings::roundRobin($ids, $specs, $resolved, $opts['points']);
				if (Engine::isFinished($specs, $resolved) && $standings) {
					$champion = $standings[0]['id'];
				}
			} else {
				$standings = Standings::elimination($ids, $specs, $resolved);
				$c = Engine::isFinished($specs, $resolved) ? Engine::champion($specs, $resolved) : 0;
				$champion = $c > 0 ? $c : null;
			}
		}

		$data = [
			'tournament' => [
				'id' => $t->getId(),
				'name' => $t->getName(),
				'description' => $t->getDescription() ?? '',
				'format' => $t->getFormat(),
				'status' => $t->getStatus(),
				'options' => $opts,
				'owner' => $t->getOwner(),
				'ownerName' => $this->users->getDisplayName($t->getOwner()) ?? $t->getOwner(),
				'permission' => $public ? 'public' : PermissionService::name($level),
				'updatedAt' => $t->getUpdatedAt(),
			],
			'participants' => array_map(fn (Participant $p) => $public ? $this->publicParticipant($p) : $p->toArray(), $participants),
			'matches' => array_map(fn (MatchRow $r) => $r->toArray(), $rows),
			'standings' => $standings,
			'champion' => $champion,
		];
		if (!$public && $level >= PermissionService::EDIT) {
			$data['tournament']['publicToken'] = $t->getPublicToken();
		}
		if (!$public && $level === PermissionService::OWNER) {
			$data['shares'] = $this->listShares($t);
		}
		return $data;
	}

	/** Public pages show names but not Nextcloud account ids. */
	private function publicParticipant(Participant $p): array {
		$a = $p->toArray();
		$a['ref'] = null;
		return $a;
	}

	// ---- tournaments ------------------------------------------------------------

	public function create(string $uid, array $data): Tournament {
		$t = new Tournament();
		$t->setOwner($uid);
		$this->applyFields($t, $data, true);
		if ($t->getName() === '') {
			throw new BadRequest('A name is required');
		}
		$now = $this->time->getTime();
		$t->setCreatedAt($now);
		$t->setUpdatedAt($now);
		$t->setStatus('draft');
		return $this->tournaments->insert($t);
	}

	public function update(Tournament $t, array $data): Tournament {
		$this->applyFields($t, $data, $t->getStatus() === 'draft');
		return $this->touch($t);
	}

	private function applyFields(Tournament $t, array $data, bool $structural): void {
		if (array_key_exists('name', $data)) {
			$name = trim((string)$data['name']);
			if ($name === '' || mb_strlen($name) > 255) {
				throw new BadRequest('The name must be 1-255 characters');
			}
			$t->setName($name);
		}
		if (array_key_exists('description', $data)) {
			$t->setDescription(trim((string)$data['description']) ?: null);
		}
		$wantsStructural = array_key_exists('format', $data) || array_key_exists('options', $data);
		if ($wantsStructural && !$structural) {
			throw new BadRequest('Format and options can only change before the tournament starts');
		}
		if (array_key_exists('format', $data)) {
			if (!in_array($data['format'], self::FORMATS, true)) {
				throw new BadRequest('Unknown format');
			}
			$t->setFormat($data['format']);
		} elseif ((string)$t->getFormat() === '') {
			throw new BadRequest('A format is required');
		}
		if (array_key_exists('options', $data) && is_array($data['options'])) {
			$o = $data['options'];
			$cur = $t->getOptionsArray();
			$points = is_array($o['points'] ?? null) ? $o['points'] : [];
			$opts = [
				'third_place' => (bool)($o['third_place'] ?? $cur['third_place']),
				'grand_final_reset' => (bool)($o['grand_final_reset'] ?? $cur['grand_final_reset']),
				'rr_legs' => in_array((int)($o['rr_legs'] ?? $cur['rr_legs']), [1, 2], true) ? (int)($o['rr_legs'] ?? $cur['rr_legs']) : 1,
				'points' => [
					'win' => (int)($points['win'] ?? $cur['points']['win']),
					'draw' => (int)($points['draw'] ?? $cur['points']['draw']),
					'loss' => (int)($points['loss'] ?? $cur['points']['loss']),
				],
			];
			$t->setOptions(json_encode($opts));
		}
	}

	private function touch(Tournament $t): Tournament {
		$t->setUpdatedAt($this->time->getTime());
		return $this->tournaments->update($t);
	}

	public function delete(Tournament $t): void {
		$this->db->beginTransaction();
		try {
			$this->matches->deleteByTournament($t->getId());
			$this->participants->deleteByTournament($t->getId());
			$this->shares->deleteByTournament($t->getId());
			$this->tournaments->delete($t);
			$this->db->commit();
		} catch (\Throwable $e) {
			$this->db->rollBack();
			throw $e;
		}
	}

	// ---- participants -------------------------------------------------------------

	private function requireDraft(Tournament $t): void {
		if ($t->getStatus() !== 'draft') {
			throw new BadRequest('Reset the tournament to change its participants');
		}
	}

	public function addParticipant(Tournament $t, string $uid, array $data): Participant {
		$this->requireDraft($t);
		$kind = (string)($data['kind'] ?? 'guest');
		if (!in_array($kind, Participant::KINDS, true)) {
			throw new BadRequest('Unknown participant kind');
		}
		$existing = $this->participants->findByTournament($t->getId());
		if (count($existing) >= 256) {
			throw new BadRequest('A tournament can have at most 256 participants');
		}
		$p = new Participant();
		$p->setTournamentId($t->getId());
		$p->setKind($kind);
		if ($kind === 'guest') {
			$p->setDisplayName($this->cleanName($data['displayName'] ?? ''));
			$p->setMembers(json_encode($this->cleanMembers($data['members'] ?? [])));
		} else {
			$ref = (string)($data['ref'] ?? '');
			foreach ($existing as $e) {
				if ($e->getKind() === $kind && $e->getRef() === $ref) {
					throw new BadRequest('That participant is already in the tournament');
				}
			}
			$info = $this->directory->describe($kind, $ref, $uid);
			$p->setRef($ref);
			$p->setDisplayName(isset($data['displayName']) && trim((string)$data['displayName']) !== ''
				? $this->cleanName($data['displayName']) : $info['displayName']);
			$p->setMembers(json_encode($info['members']));
		}
		$p->setSeed(count($existing) + 1);
		$p = $this->participants->insert($p);
		$this->touch($t);
		return $p;
	}

	/** Names can always be corrected, even mid-tournament. */
	public function updateParticipant(Tournament $t, int $pid, array $data): Participant {
		$p = $this->findParticipant($t, $pid);
		if (array_key_exists('displayName', $data)) {
			$p->setDisplayName($this->cleanName($data['displayName']));
		}
		if (array_key_exists('members', $data) && $p->getKind() === 'guest') {
			$p->setMembers(json_encode($this->cleanMembers($data['members'])));
		}
		$p = $this->participants->update($p);
		$this->touch($t);
		return $p;
	}

	public function removeParticipant(Tournament $t, int $pid): void {
		$this->requireDraft($t);
		$this->participants->delete($this->findParticipant($t, $pid));
		$this->renumber($t, null);
	}

	/** @param list<int> $order participant ids, best seed first */
	public function reorder(Tournament $t, array $order): void {
		$this->requireDraft($t);
		$this->renumber($t, array_map('intval', $order));
	}

	public function shuffle(Tournament $t): void {
		$this->requireDraft($t);
		$ids = array_map(fn (Participant $p) => $p->getId(), $this->participants->findByTournament($t->getId()));
		shuffle($ids);
		$this->renumber($t, $ids);
	}

	private function renumber(Tournament $t, ?array $order): void {
		$list = $this->participants->findByTournament($t->getId());
		if ($order !== null) {
			$byId = [];
			foreach ($list as $p) {
				$byId[$p->getId()] = $p;
			}
			if (count($order) !== count($byId) || array_diff($order, array_keys($byId))) {
				throw new BadRequest('The order must list every participant once');
			}
			$list = array_map(fn ($id) => $byId[$id], $order);
		}
		foreach ($list as $i => $p) {
			if ($p->getSeed() !== $i + 1) {
				$p->setSeed($i + 1);
				$this->participants->update($p);
			}
		}
		$this->touch($t);
	}

	private function findParticipant(Tournament $t, int $pid): Participant {
		foreach ($this->participants->findByTournament($t->getId()) as $p) {
			if ($p->getId() === $pid) {
				return $p;
			}
		}
		throw new NotFound('Participant not found');
	}

	private function cleanName(mixed $name): string {
		$name = trim((string)$name);
		if ($name === '' || mb_strlen($name) > 255) {
			throw new BadRequest('Participant names must be 1-255 characters');
		}
		return $name;
	}

	private function cleanMembers(mixed $members): array {
		if (!is_array($members)) {
			return [];
		}
		$out = [];
		foreach ($members as $m) {
			$m = trim((string)$m);
			if ($m !== '') {
				$out[] = mb_substr($m, 0, 255);
			}
		}
		return array_slice($out, 0, 100);
	}

	// ---- running ------------------------------------------------------------------

	public function start(Tournament $t): Tournament {
		$this->requireDraft($t);
		$participants = $this->participants->findByTournament($t->getId());
		if (count($participants) < 2) {
			throw new BadRequest('Add at least 2 participants first');
		}
		$ids = array_map(fn (Participant $p) => $p->getId(), $participants);
		$specs = Generator::generate($t->getFormat(), $ids, $t->getOptionsArray());

		$this->db->beginTransaction();
		try {
			$this->matches->deleteByTournament($t->getId());
			$rows = [];
			foreach ($specs as $i => $s) {
				$r = new MatchRow();
				$r->setTournamentId($t->getId());
				$r->setMkey($s['key']);
				$r->setOrd($i);
				$r->setBracket($s['bracket']);
				$r->setRnd($s['round']);
				$r->setPos($s['position']);
				$r->setStage((float)$s['stage']);
				$r->setAInit($s['aInit']);
				$r->setBInit($s['bInit']);
				$r->setAFeed($s['aFeed'] ? implode(':', $s['aFeed']) : null);
				$r->setBFeed($s['bFeed'] ? implode(':', $s['bFeed']) : null);
				$rows[] = $this->matches->insert($r);
			}
			$this->store($rows, Engine::resolve($specs));
			$t->setStatus('running');
			$this->touch($t);
			$this->db->commit();
		} catch (\Throwable $e) {
			$this->db->rollBack();
			throw $e;
		}
		return $t;
	}

	/** Back to draft: all matches and results are deleted. */
	public function reset(Tournament $t): Tournament {
		$this->matches->deleteByTournament($t->getId());
		$t->setStatus('draft');
		return $this->touch($t);
	}

	/**
	 * Records (or with null scores, clears) a result. If later matches already have results
	 * that depend on this one, throws Conflict unless $force, in which case those later
	 * results are cleared.
	 */
	public function report(Tournament $t, int $matchId, ?int $scoreA, ?int $scoreB, bool $force): void {
		if ($t->getStatus() === 'draft') {
			throw new BadRequest('The tournament has not started');
		}
		$rows = $this->matches->findByTournament($t->getId());
		$target = null;
		foreach ($rows as $r) {
			if ($r->getId() === $matchId) {
				$target = $r;
			}
		}
		if ($target === null) {
			throw new NotFound('Match not found');
		}
		if (!in_array($target->getStatus(), [Engine::STATUS_READY, Engine::STATUS_DONE], true)) {
			throw new BadRequest('This match is not ready to be played');
		}
		if (($scoreA === null) !== ($scoreB === null)) {
			throw new BadRequest('Give both scores, or neither to clear the result');
		}
		if ($scoreA !== null) {
			try {
				Engine::validateScore($target->getBracket(), $scoreA, $scoreB);
			} catch (\InvalidArgumentException $e) {
				throw new BadRequest($e->getMessage());
			}
		}
		$target->setScoreA($scoreA);
		$target->setScoreB($scoreB);

		$previous = [];
		foreach ($rows as $r) {
			$previous[$r->getMkey()] = ['a' => $r->getAId(), 'b' => $r->getBId()];
		}
		$byKey = [];
		foreach ($rows as $r) {
			$byKey[$r->getMkey()] = $r;
		}

		// Clear dependent results until the graph is consistent (bounded by the match count).
		$cleared = [];
		for ($i = 0; $i <= count($rows); $i++) {
			$specs = array_map(fn (MatchRow $r) => $r->toSpec(), $rows);
			$resolved = Engine::resolve($specs);
			$conflicts = array_values(array_diff(Engine::conflicts($specs, $resolved, $previous), [$target->getMkey()]));
			if ($conflicts === []) {
				break;
			}
			if (!$force) {
				throw new Conflict(
					'Later results depend on this match. Changing it will clear them.',
					array_map(fn ($k) => $byKey[$k]->getId(), $conflicts),
				);
			}
			foreach ($conflicts as $k) {
				$byKey[$k]->setScoreA(null);
				$byKey[$k]->setScoreB(null);
				$cleared[] = $k;
			}
		}

		$this->db->beginTransaction();
		try {
			$this->store($rows, $resolved);
			$t->setStatus(Engine::isFinished($specs, $resolved) ? 'finished' : 'running');
			$this->touch($t);
			$this->db->commit();
		} catch (\Throwable $e) {
			$this->db->rollBack();
			throw $e;
		}
	}

	/** @param list<MatchRow> $rows */
	private function store(array $rows, array $resolved): void {
		foreach ($rows as $r) {
			$x = $resolved[$r->getMkey()];
			if ($r->getAId() !== $x['a']) {
				$r->setAId($x['a']);
			}
			if ($r->getBId() !== $x['b']) {
				$r->setBId($x['b']);
			}
			if ($r->getWinnerId() !== $x['winner']) {
				$r->setWinnerId($x['winner']);
			}
			if ($r->getStatus() !== $x['status']) {
				$r->setStatus($x['status']);
			}
			$this->matches->update($r);
		}
	}

	// ---- sharing ------------------------------------------------------------------

	public function listShares(Tournament $t): array {
		return array_map(function (Share $s) {
			$name = $s->getShareType() === 'user'
				? ($this->users->getDisplayName($s->getShareWith()) ?? $s->getShareWith())
				: ($this->groups->get($s->getShareWith())?->getDisplayName() ?? $s->getShareWith());
			return ['id' => $s->getId(), 'type' => $s->getShareType(), 'with' => $s->getShareWith(),
				'displayName' => $name, 'permission' => $s->getPermission()];
		}, $this->shares->findByTournament($t->getId()));
	}

	public function addShare(Tournament $t, string $type, string $with, string $permission): void {
		if (!in_array($type, Share::TYPES, true) || !in_array($permission, Share::PERMISSIONS, true)) {
			throw new BadRequest('Invalid share');
		}
		if ($type === 'user' && ($this->users->get($with) === null || $with === $t->getOwner())) {
			throw new BadRequest('Unknown user');
		}
		if ($type === 'group' && $this->groups->get($with) === null) {
			throw new BadRequest('Unknown group');
		}
		foreach ($this->shares->findByTournament($t->getId()) as $s) {
			if ($s->getShareType() === $type && $s->getShareWith() === $with) {
				$s->setPermission($permission);
				$this->shares->update($s);
				return;
			}
		}
		$s = new Share();
		$s->setTournamentId($t->getId());
		$s->setShareType($type);
		$s->setShareWith($with);
		$s->setPermission($permission);
		$this->shares->insert($s);
	}

	public function removeShare(Tournament $t, int $shareId): void {
		foreach ($this->shares->findByTournament($t->getId()) as $s) {
			if ($s->getId() === $shareId) {
				$this->shares->delete($s);
				return;
			}
		}
		throw new NotFound('Share not found');
	}

	public function setPublicLink(Tournament $t, bool $enabled): Tournament {
		$t->setPublicToken($enabled
			? ($t->getPublicToken() ?? $this->random->generate(32, ISecureRandom::CHAR_ALPHANUMERIC))
			: null);
		return $this->touch($t);
	}
}
