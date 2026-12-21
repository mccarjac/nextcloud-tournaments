<template>
	<div class="standings">
		<table>
			<thead>
				<tr v-if="roundRobin">
					<th>#</th>
					<th class="name">
						{{ t('tournaments', 'Participant') }}
					</th>
					<th :title="t('tournaments', 'Played')">
						{{ t('tournaments', 'P') }}
					</th>
					<th :title="t('tournaments', 'Won')">
						{{ t('tournaments', 'W') }}
					</th>
					<th :title="t('tournaments', 'Drawn')">
						{{ t('tournaments', 'D') }}
					</th>
					<th :title="t('tournaments', 'Lost')">
						{{ t('tournaments', 'L') }}
					</th>
					<th :title="t('tournaments', 'Points scored')">
						{{ t('tournaments', 'For') }}
					</th>
					<th :title="t('tournaments', 'Points conceded')">
						{{ t('tournaments', 'Against') }}
					</th>
					<th :title="t('tournaments', 'Point difference')">
						+/−
					</th>
					<th>{{ t('tournaments', 'Pts') }}</th>
				</tr>
				<tr v-else>
					<th>#</th>
					<th class="name">
						{{ t('tournaments', 'Participant') }}
					</th>
					<th>{{ t('tournaments', 'Wins') }}</th>
					<th>{{ t('tournaments', 'Losses') }}</th>
				</tr>
			</thead>
			<tbody>
				<tr v-for="row in standings" :key="row.id" :class="{ top: row.rank === 1 }">
					<td class="rank">
						{{ row.rank ?? '–' }}
					</td>
					<td class="name">
						{{ names[row.id] ?? '?' }}
						<span v-if="!roundRobin && row.rank === null" class="alive">{{ t('tournaments', 'still in') }}</span>
					</td>
					<template v-if="roundRobin">
						<td>{{ row.played }}</td>
						<td>{{ row.won }}</td>
						<td>{{ row.drawn }}</td>
						<td>{{ row.lost }}</td>
						<td>{{ row.for }}</td>
						<td>{{ row.against }}</td>
						<td>{{ row.diff > 0 ? '+' + row.diff : row.diff }}</td>
						<td class="points">
							{{ row.points }}
						</td>
					</template>
					<template v-else>
						<td>{{ row.wins }}</td>
						<td>{{ row.losses }}</td>
					</template>
				</tr>
			</tbody>
		</table>
		<p v-if="roundRobin" class="hint">
			{{ t('tournaments', 'Ties are broken by point difference, then points scored, then head-to-head results.') }}
		</p>
	</div>
</template>

<script setup>
import { t } from '@nextcloud/l10n'

defineProps({
	standings: { type: Array, required: true },
	names: { type: Object, required: true },
	roundRobin: { type: Boolean, default: false },
})
</script>

<style scoped lang="scss">
.standings {
	overflow-x: auto;
}

table {
	border-collapse: collapse;
	min-width: 360px;
}

th,
td {
	padding: 6px 10px;
	text-align: end;
	font-variant-numeric: tabular-nums;
	border-bottom: 1px solid var(--color-border);
}

th {
	color: var(--color-text-maxcontrast);
	font-weight: normal;
}

.name {
	text-align: start;
	min-width: 180px;
}

.rank {
	color: var(--color-text-maxcontrast);
}

.points {
	font-weight: bold;
}

tr.top td {
	font-weight: bold;
}

.alive {
	margin-inline-start: 6px;
	font-size: 0.85em;
	font-weight: normal;
	color: var(--color-primary-element);
}

.hint {
	margin-top: 8px;
	color: var(--color-text-maxcontrast);
}
</style>
