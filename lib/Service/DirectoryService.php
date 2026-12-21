<?php

declare(strict_types=1);

namespace OCA\Tournaments\Service;

use OCP\IGroupManager;
use OCP\IUserManager;
use OCP\Teams\ITeamManager;
use Psr\Log\LoggerInterface;

/** Finds Nextcloud users, groups and teams to add as participants or share targets. */
class DirectoryService {
	private const LIMIT = 10;

	public function __construct(
		private IUserManager $users,
		private IGroupManager $groups,
		private ITeamManager $teams,
		private LoggerInterface $logger,
	) {
	}

	/** @return list<array{kind:string, ref:string, displayName:string}> */
	public function search(string $q, string $uid, bool $withTeams = true): array {
		$out = [];
		foreach ($this->users->searchDisplayName($q, self::LIMIT) as $u) {
			$out[] = ['kind' => 'user', 'ref' => $u->getUID(), 'displayName' => $u->getDisplayName()];
		}
		foreach ($this->groups->search($q, self::LIMIT) as $g) {
			$out[] = ['kind' => 'group', 'ref' => $g->getGID(), 'displayName' => $g->getDisplayName()];
		}
		if ($withTeams && $this->teams->hasTeamSupport()) {
			try {
				foreach ($this->teams->getTeamsForUser($uid) as $team) {
					if ($q === '' || mb_stripos($team->getDisplayName(), $q) !== false) {
						$out[] = ['kind' => 'team', 'ref' => $team->getId(), 'displayName' => $team->getDisplayName()];
					}
				}
			} catch (\Throwable $e) {
				$this->logger->warning('Team search failed', ['exception' => $e]);
			}
		}
		return $out;
	}

	/**
	 * Resolves a Nextcloud participant to its display name and member list.
	 * @return array{displayName:string, members:list<string>}
	 */
	public function describe(string $kind, string $ref, string $uid): array {
		switch ($kind) {
			case 'user':
				$u = $this->users->get($ref) ?? throw new BadRequest("Unknown user $ref");
				return ['displayName' => $u->getDisplayName(), 'members' => []];
			case 'group':
				$g = $this->groups->get($ref) ?? throw new BadRequest("Unknown group $ref");
				$members = array_map(fn ($u) => $u->getDisplayName(), $g->getUsers());
				sort($members, SORT_NATURAL | SORT_FLAG_CASE);
				return ['displayName' => $g->getDisplayName(), 'members' => array_values($members)];
			case 'team':
				$team = $this->teams->getTeam($ref, $uid) ?? throw new BadRequest('Unknown team');
				$members = [];
				try {
					$members = array_values($this->teams->getMembersOfTeam($ref, $uid));
				} catch (\Throwable $e) {
					$this->logger->warning('Could not list team members', ['exception' => $e]);
				}
				sort($members, SORT_NATURAL | SORT_FLAG_CASE);
				return ['displayName' => $team->getDisplayName(), 'members' => $members];
			default:
				throw new BadRequest("Unknown participant kind $kind");
		}
	}
}
