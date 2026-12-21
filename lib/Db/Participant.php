<?php

declare(strict_types=1);

namespace OCA\Tournaments\Db;

use OCP\AppFramework\Db\Entity;

/**
 * @method int getTournamentId()
 * @method void setTournamentId(int $v)
 * @method string getKind()
 * @method void setKind(string $v)
 * @method ?string getRef()
 * @method void setRef(?string $v)
 * @method string getDisplayName()
 * @method void setDisplayName(string $v)
 * @method int getSeed()
 * @method void setSeed(int $v)
 * @method ?string getMembers()
 * @method void setMembers(?string $v)
 */
class Participant extends Entity {
	public const KINDS = ['user', 'group', 'team', 'guest'];

	protected $tournamentId = 0;
	protected $kind;
	protected $ref;
	protected $displayName;
	protected $seed = 0;
	protected $members;

	public function __construct() {
		$this->addType('tournamentId', 'integer');
		$this->addType('seed', 'integer');
	}

	public function toArray(): array {
		return [
			'id' => $this->getId(),
			'kind' => $this->kind,
			'ref' => $this->ref,
			'displayName' => $this->displayName,
			'seed' => $this->seed,
			'members' => json_decode($this->members ?? '[]', true) ?: [],
		];
	}
}
