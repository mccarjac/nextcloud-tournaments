<?php

declare(strict_types=1);

namespace OCA\Tournaments\Db;

use OCP\AppFramework\Db\Entity;

/**
 * @method string getOwner()
 * @method void setOwner(string $v)
 * @method string getName()
 * @method void setName(string $v)
 * @method ?string getDescription()
 * @method void setDescription(?string $v)
 * @method string getFormat()
 * @method void setFormat(string $v)
 * @method string getStatus()
 * @method void setStatus(string $v)
 * @method ?string getOptions()
 * @method void setOptions(?string $v)
 * @method ?string getPublicToken()
 * @method void setPublicToken(?string $v)
 * @method int getCreatedAt()
 * @method void setCreatedAt(int $v)
 * @method int getUpdatedAt()
 * @method void setUpdatedAt(int $v)
 */
class Tournament extends Entity {
	protected $owner;
	protected $name;
	protected $description;
	protected $format;
	protected $status;
	protected $options;
	protected $publicToken;
	protected $createdAt = 0;
	protected $updatedAt = 0;

	public const DEFAULT_OPTIONS = [
		'third_place' => false,
		'grand_final_reset' => true,
		'rr_legs' => 1,
		'points' => ['win' => 3, 'draw' => 1, 'loss' => 0],
	];

	public function __construct() {
		$this->addType('createdAt', 'integer');
		$this->addType('updatedAt', 'integer');
	}

	public function getOptionsArray(): array {
		$o = json_decode($this->options ?? '', true);
		return array_replace_recursive(self::DEFAULT_OPTIONS, is_array($o) ? $o : []);
	}
}
