<?php

declare(strict_types=1);

namespace OCA\Tournaments\Migration;

use Closure;
use OCP\DB\ISchemaWrapper;
use OCP\DB\Types;
use OCP\Migration\IOutput;
use OCP\Migration\SimpleMigrationStep;

class Version000100Date20261221000000 extends SimpleMigrationStep {
	public function changeSchema(IOutput $output, Closure $schemaClosure, array $options): ?ISchemaWrapper {
		/** @var ISchemaWrapper $schema */
		$schema = $schemaClosure();

		if (!$schema->hasTable('tnmt_tournaments')) {
			$t = $schema->createTable('tnmt_tournaments');
			$t->addColumn('id', Types::BIGINT, ['autoincrement' => true, 'notnull' => true, 'unsigned' => true]);
			$t->addColumn('owner', Types::STRING, ['notnull' => true, 'length' => 64]);
			$t->addColumn('name', Types::STRING, ['notnull' => true, 'length' => 255]);
			$t->addColumn('description', Types::TEXT, ['notnull' => false]);
			$t->addColumn('format', Types::STRING, ['notnull' => true, 'length' => 16]);
			$t->addColumn('status', Types::STRING, ['notnull' => true, 'length' => 16, 'default' => 'draft']);
			$t->addColumn('options', Types::TEXT, ['notnull' => false]);
			$t->addColumn('public_token', Types::STRING, ['notnull' => false, 'length' => 64]);
			$t->addColumn('created_at', Types::BIGINT, ['notnull' => true, 'default' => 0]);
			$t->addColumn('updated_at', Types::BIGINT, ['notnull' => true, 'default' => 0]);
			$t->setPrimaryKey(['id']);
			$t->addIndex(['owner'], 'tnmt_t_owner');
			$t->addUniqueIndex(['public_token'], 'tnmt_t_token');
		}

		if (!$schema->hasTable('tnmt_participants')) {
			$t = $schema->createTable('tnmt_participants');
			$t->addColumn('id', Types::BIGINT, ['autoincrement' => true, 'notnull' => true, 'unsigned' => true]);
			$t->addColumn('tournament_id', Types::BIGINT, ['notnull' => true, 'unsigned' => true]);
			$t->addColumn('kind', Types::STRING, ['notnull' => true, 'length' => 8]);
			$t->addColumn('ref', Types::STRING, ['notnull' => false, 'length' => 255]);
			$t->addColumn('display_name', Types::STRING, ['notnull' => true, 'length' => 255]);
			$t->addColumn('seed', Types::INTEGER, ['notnull' => true, 'default' => 0]);
			$t->addColumn('members', Types::TEXT, ['notnull' => false]);
			$t->setPrimaryKey(['id']);
			$t->addIndex(['tournament_id'], 'tnmt_p_tournament');
		}

		if (!$schema->hasTable('tnmt_matches')) {
			$t = $schema->createTable('tnmt_matches');
			$t->addColumn('id', Types::BIGINT, ['autoincrement' => true, 'notnull' => true, 'unsigned' => true]);
			$t->addColumn('tournament_id', Types::BIGINT, ['notnull' => true, 'unsigned' => true]);
			$t->addColumn('mkey', Types::STRING, ['notnull' => true, 'length' => 16]);
			$t->addColumn('ord', Types::INTEGER, ['notnull' => true, 'default' => 0]);
			$t->addColumn('bracket', Types::STRING, ['notnull' => true, 'length' => 4]);
			$t->addColumn('rnd', Types::INTEGER, ['notnull' => true]);
			$t->addColumn('pos', Types::INTEGER, ['notnull' => true]);
			$t->addColumn('stage', Types::FLOAT, ['notnull' => true, 'default' => 0]);
			$t->addColumn('a_init', Types::BIGINT, ['notnull' => false]);
			$t->addColumn('b_init', Types::BIGINT, ['notnull' => false]);
			$t->addColumn('a_feed', Types::STRING, ['notnull' => false, 'length' => 24]);
			$t->addColumn('b_feed', Types::STRING, ['notnull' => false, 'length' => 24]);
			$t->addColumn('score_a', Types::INTEGER, ['notnull' => false]);
			$t->addColumn('score_b', Types::INTEGER, ['notnull' => false]);
			// Derived by the engine on every change (cached so the API can return them).
			$t->addColumn('a_id', Types::BIGINT, ['notnull' => true, 'default' => 0]);
			$t->addColumn('b_id', Types::BIGINT, ['notnull' => true, 'default' => 0]);
			$t->addColumn('winner_id', Types::BIGINT, ['notnull' => true, 'default' => 0]);
			$t->addColumn('status', Types::STRING, ['notnull' => true, 'length' => 8, 'default' => 'pending']);
			$t->setPrimaryKey(['id']);
			$t->addIndex(['tournament_id'], 'tnmt_m_tournament');
		}

		if (!$schema->hasTable('tnmt_shares')) {
			$t = $schema->createTable('tnmt_shares');
			$t->addColumn('id', Types::BIGINT, ['autoincrement' => true, 'notnull' => true, 'unsigned' => true]);
			$t->addColumn('tournament_id', Types::BIGINT, ['notnull' => true, 'unsigned' => true]);
			$t->addColumn('share_type', Types::STRING, ['notnull' => true, 'length' => 8]);
			$t->addColumn('share_with', Types::STRING, ['notnull' => true, 'length' => 64]);
			$t->addColumn('permission', Types::STRING, ['notnull' => true, 'length' => 8]);
			$t->setPrimaryKey(['id']);
			$t->addIndex(['tournament_id'], 'tnmt_s_tournament');
			$t->addIndex(['share_type', 'share_with'], 'tnmt_s_with');
		}

		return $schema;
	}
}
