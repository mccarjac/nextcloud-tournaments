<?php

declare(strict_types=1);

namespace OCA\Tournaments\Db;

use OCP\AppFramework\Db\Entity;

/**
 * One match. ("Match" is a reserved word in PHP.)
 *
 * @method int getTournamentId()
 * @method void setTournamentId(int $v)
 * @method string getMkey()
 * @method void setMkey(string $v)
 * @method int getOrd()
 * @method void setOrd(int $v)
 * @method string getBracket()
 * @method void setBracket(string $v)
 * @method int getRnd()
 * @method void setRnd(int $v)
 * @method int getPos()
 * @method void setPos(int $v)
 * @method float getStage()
 * @method void setStage(float $v)
 * @method ?int getAInit()
 * @method void setAInit(?int $v)
 * @method ?int getBInit()
 * @method void setBInit(?int $v)
 * @method ?string getAFeed()
 * @method void setAFeed(?string $v)
 * @method ?string getBFeed()
 * @method void setBFeed(?string $v)
 * @method ?int getScoreA()
 * @method void setScoreA(?int $v)
 * @method ?int getScoreB()
 * @method void setScoreB(?int $v)
 * @method int getAId()
 * @method void setAId(int $v)
 * @method int getBId()
 * @method void setBId(int $v)
 * @method int getWinnerId()
 * @method void setWinnerId(int $v)
 * @method string getStatus()
 * @method void setStatus(string $v)
 */
class MatchRow extends Entity {
	protected $tournamentId = 0;
	protected $mkey;
	protected $ord = 0;
	protected $bracket;
	protected $rnd = 0;
	protected $pos = 0;
	protected $stage = 0.0;
	protected $aInit;
	protected $bInit;
	protected $aFeed;
	protected $bFeed;
	protected $scoreA;
	protected $scoreB;
	protected $aId = 0;
	protected $bId = 0;
	protected $winnerId = 0;
	protected $status = 'pending';

	public function __construct() {
		foreach (['tournamentId', 'ord', 'rnd', 'pos', 'aInit', 'bInit', 'scoreA', 'scoreB', 'aId', 'bId', 'winnerId'] as $f) {
			$this->addType($f, 'integer');
		}
		$this->addType('stage', 'float');
	}

	/** Engine spec for this row. */
	public function toSpec(): array {
		$feed = fn (?string $f) => $f === null ? null : explode(':', $f, 2);
		return [
			'key' => $this->mkey, 'bracket' => $this->bracket, 'round' => $this->rnd, 'position' => $this->pos,
			'stage' => $this->stage, 'aInit' => $this->aInit, 'bInit' => $this->bInit,
			'aFeed' => $feed($this->aFeed), 'bFeed' => $feed($this->bFeed),
			'scoreA' => $this->scoreA, 'scoreB' => $this->scoreB,
		];
	}

	public function toArray(): array {
		$p = fn (int $v) => $v > 0 ? $v : null;
		return [
			'id' => $this->getId(), 'key' => $this->mkey, 'bracket' => $this->bracket,
			'round' => $this->rnd, 'position' => $this->pos, 'status' => $this->status,
			'a' => $p($this->aId), 'b' => $p($this->bId),
			'aEmpty' => $this->aId === -1, 'bEmpty' => $this->bId === -1,
			'scoreA' => $this->scoreA, 'scoreB' => $this->scoreB, 'winner' => $p($this->winnerId),
			'aFrom' => $this->aFeed, 'bFrom' => $this->bFeed,
		];
	}
}
