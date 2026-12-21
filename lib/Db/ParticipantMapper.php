<?php

declare(strict_types=1);

namespace OCA\Tournaments\Db;

use OCP\AppFramework\Db\QBMapper;
use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IDBConnection;

/** @extends QBMapper<Participant> */
class ParticipantMapper extends QBMapper {
	public function __construct(IDBConnection $db) {
		parent::__construct($db, 'tnmt_participants', Participant::class);
	}

	/** @return list<Participant> */
	public function findByTournament(int $tournamentId): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('*')->from($this->getTableName())
			->where($qb->expr()->eq('tournament_id', $qb->createNamedParameter($tournamentId, IQueryBuilder::PARAM_INT)))
			->orderBy('seed', 'ASC')->addOrderBy('id', 'ASC');
		return $this->findEntities($qb);
	}

	public function deleteByTournament(int $tournamentId): void {
		$qb = $this->db->getQueryBuilder();
		$qb->delete($this->getTableName())
			->where($qb->expr()->eq('tournament_id', $qb->createNamedParameter($tournamentId, IQueryBuilder::PARAM_INT)));
		$qb->executeStatement();
	}
}
