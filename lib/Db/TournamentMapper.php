<?php

declare(strict_types=1);

namespace OCA\Tournaments\Db;

use OCP\AppFramework\Db\QBMapper;
use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IDBConnection;

/** @extends QBMapper<Tournament> */
class TournamentMapper extends QBMapper {
	public function __construct(IDBConnection $db) {
		parent::__construct($db, 'tnmt_tournaments', Tournament::class);
	}

	public function find(int $id): Tournament {
		$qb = $this->db->getQueryBuilder();
		$qb->select('*')->from($this->getTableName())
			->where($qb->expr()->eq('id', $qb->createNamedParameter($id, IQueryBuilder::PARAM_INT)));
		return $this->findEntity($qb);
	}

	public function findByToken(string $token): Tournament {
		$qb = $this->db->getQueryBuilder();
		$qb->select('*')->from($this->getTableName())
			->where($qb->expr()->eq('public_token', $qb->createNamedParameter($token)));
		return $this->findEntity($qb);
	}

	/** @return list<Tournament> */
	public function findOwnedBy(string $uid): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('*')->from($this->getTableName())
			->where($qb->expr()->eq('owner', $qb->createNamedParameter($uid)))
			->orderBy('updated_at', 'DESC');
		return $this->findEntities($qb);
	}

	/**
	 * @param list<int> $ids
	 * @return list<Tournament>
	 */
	public function findIds(array $ids): array {
		if ($ids === []) {
			return [];
		}
		$qb = $this->db->getQueryBuilder();
		$qb->select('*')->from($this->getTableName())
			->where($qb->expr()->in('id', $qb->createNamedParameter($ids, IQueryBuilder::PARAM_INT_ARRAY)))
			->orderBy('updated_at', 'DESC');
		return $this->findEntities($qb);
	}
}
