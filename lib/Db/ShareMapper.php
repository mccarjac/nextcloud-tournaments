<?php

declare(strict_types=1);

namespace OCA\Tournaments\Db;

use OCP\AppFramework\Db\QBMapper;
use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IDBConnection;

/** @extends QBMapper<Share> */
class ShareMapper extends QBMapper {
	public function __construct(IDBConnection $db) {
		parent::__construct($db, 'tnmt_shares', Share::class);
	}

	/** @return list<Share> */
	public function findByTournament(int $tournamentId): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('*')->from($this->getTableName())
			->where($qb->expr()->eq('tournament_id', $qb->createNamedParameter($tournamentId, IQueryBuilder::PARAM_INT)))
			->orderBy('id', 'ASC')->addOrderBy('id', 'ASC');
		return $this->findEntities($qb);
	}

	public function deleteByTournament(int $tournamentId): void {
		$qb = $this->db->getQueryBuilder();
		$qb->delete($this->getTableName())
			->where($qb->expr()->eq('tournament_id', $qb->createNamedParameter($tournamentId, IQueryBuilder::PARAM_INT)));
		$qb->executeStatement();
	}
	/**
	 * Tournament ids shared with the user directly or through one of their groups.
	 * @param list<string> $groupIds
	 * @return list<int>
	 */
	public function tournamentIdsFor(string $uid, array $groupIds): array {
		$qb = $this->db->getQueryBuilder();
		$or = [$qb->expr()->andX(
			$qb->expr()->eq('share_type', $qb->createNamedParameter('user')),
			$qb->expr()->eq('share_with', $qb->createNamedParameter($uid)),
		)];
		if ($groupIds !== []) {
			$or[] = $qb->expr()->andX(
				$qb->expr()->eq('share_type', $qb->createNamedParameter('group')),
				$qb->expr()->in('share_with', $qb->createNamedParameter($groupIds, IQueryBuilder::PARAM_STR_ARRAY)),
			);
		}
		$qb->selectDistinct('tournament_id')->from($this->getTableName())->where($qb->expr()->orX(...$or));
		$res = $qb->executeQuery();
		$ids = array_map('intval', $res->fetchAll(\PDO::FETCH_COLUMN));
		$res->closeCursor();
		return $ids;
	}
}
