<?php

declare(strict_types=1);

namespace OCA\Tournaments\Service;

use OCA\Tournaments\Db\ShareMapper;
use OCA\Tournaments\Db\Tournament;
use OCP\IGroupManager;

class PermissionService {
	public const NONE = 0;
	public const VIEW = 1;
	public const EDIT = 2;
	public const OWNER = 3;

	public function __construct(
		private ShareMapper $shares,
		private IGroupManager $groups,
	) {
	}

	public function level(Tournament $t, ?string $uid): int {
		if ($uid === null) {
			return self::NONE;
		}
		if ($t->getOwner() === $uid) {
			return self::OWNER;
		}
		$level = self::NONE;
		foreach ($this->shares->findByTournament($t->getId()) as $s) {
			$applies = $s->getShareType() === 'user'
				? $s->getShareWith() === $uid
				: $this->groups->isInGroup($uid, $s->getShareWith());
			if ($applies) {
				$level = max($level, $s->getPermission() === 'edit' ? self::EDIT : self::VIEW);
			}
		}
		return $level;
	}

	public function require(Tournament $t, ?string $uid, int $needed): int {
		$level = $this->level($t, $uid);
		if ($level === self::NONE) {
			throw new NotFound('Tournament not found');
		}
		if ($level < $needed) {
			throw new Forbidden('You do not have permission to do this');
		}
		return $level;
	}

	public static function name(int $level): string {
		return ['none', 'view', 'edit', 'owner'][$level];
	}
}
