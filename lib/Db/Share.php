<?php

declare(strict_types=1);

namespace OCA\Tournaments\Db;

use OCP\AppFramework\Db\Entity;

/**
 * @method int getTournamentId()
 * @method void setTournamentId(int $v)
 * @method string getShareType()
 * @method void setShareType(string $v)
 * @method string getShareWith()
 * @method void setShareWith(string $v)
 * @method string getPermission()
 * @method void setPermission(string $v)
 */
class Share extends Entity {
	public const TYPES = ['user', 'group'];
	public const PERMISSIONS = ['view', 'edit'];

	protected $tournamentId = 0;
	protected $shareType;
	protected $shareWith;
	protected $permission;

	public function __construct() {
		$this->addType('tournamentId', 'integer');
	}
}
