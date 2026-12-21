<template>
	<div class="bracket-view">
		<div v-for="section in sections" :key="section.id" class="block">
			<h3 v-if="sections.length > 1 && !(format === 'single' && section.id === 'W')">
				{{ section.title }}
			</h3>
			<div class="bracket">
				<div v-for="(col, ci) in section.columns"
					:key="col.round"
					class="column"
					:class="{ first: ci === 0, last: ci === section.columns.length - 1 }">
					<h4 class="round-name">
						{{ col.title }}
					</h4>
					<div class="matches">
						<div v-for="m in col.matches" :key="m.id" class="slot">
							<MatchCard v-if="m.status !== 'void'"
								:match="m"
								:names="names"
								:numbers="numbers"
								:editable="editable"
								@open="emit('open', $event)" />
							<div v-else class="void" />
						</div>
					</div>
				</div>
			</div>
		</div>
	</div>
</template>

<script setup>
import { computed } from 'vue'
import { t } from '@nextcloud/l10n'
import MatchCard from './MatchCard.vue'

const props = defineProps({
	matches: { type: Array, required: true },
	names: { type: Object, required: true },
	format: { type: String, required: true },
	editable: { type: Boolean, default: false },
})
const emit = defineEmits(['open'])

// Matches that are actually played get a number, in play order.
const numbers = computed(() => {
	const out = {}
	let i = 0
	for (const m of props.matches) {
		if (m.status !== 'void' && m.status !== 'bye') {
			out[m.key] = ++i
		}
	}
	return out
})

function columns(list, titleFor) {
	const byRound = new Map()
	for (const m of list) {
		if (!byRound.has(m.round)) {
			byRound.set(m.round, [])
		}
		byRound.get(m.round).push(m)
	}
	const rounds = [...byRound.keys()].sort((a, b) => a - b)
	return rounds.map((r) => ({
		round: r,
		title: titleFor(r, rounds.length),
		matches: byRound.get(r).sort((a, b) => a.position - b.position),
	}))
}

function eliminationTitle(r, total, prefix) {
	const fromEnd = total - r
	if (fromEnd === 0) {
		return prefix ? t('tournaments', '{prefix} final', { prefix }) : t('tournaments', 'Final')
	}
	if (fromEnd === 1 && !prefix) {
		return t('tournaments', 'Semifinals')
	}
	if (fromEnd === 2 && !prefix) {
		return t('tournaments', 'Quarterfinals')
	}
	return t('tournaments', 'Round {r}', { r })
}

const sections = computed(() => {
	const by = (b) => props.matches.filter((m) => m.bracket === b)
	if (props.format === 'single') {
		const out = [{
			id: 'W',
			title: t('tournaments', 'Bracket'),
			columns: columns(by('W'), (r, total) => eliminationTitle(r, total, '')),
		}]
		if (by('P3').length) {
			out.push({ id: 'P3', title: t('tournaments', 'Third place'), columns: [{ round: 1, title: t('tournaments', 'Third-place match'), matches: by('P3') }] })
		}
		return out
	}
	const finals = [...by('GF'), ...by('GF2').filter((m) => m.status !== 'void')]
	return [
		{ id: 'W', title: t('tournaments', 'Winners bracket'), columns: columns(by('W'), (r, total) => eliminationTitle(r, total, t('tournaments', 'Winners'))) },
		{ id: 'L', title: t('tournaments', 'Losers bracket'), columns: columns(by('L'), (r, total) => eliminationTitle(r, total, t('tournaments', 'Losers'))) },
		{
			id: 'F',
			title: t('tournaments', 'Grand final'),
			columns: finals.map((m, i) => ({
				round: i + 1,
				title: i === 0 ? t('tournaments', 'Grand final') : t('tournaments', 'Deciding match'),
				matches: [m],
			})),
		},
	].filter((s) => s.columns.length)
})
</script>

<style scoped lang="scss">
.block {
	margin-bottom: 28px;

	h3 {
		margin: 0 0 8px;
	}
}

.bracket {
	display: flex;
	overflow-x: auto;
	padding-bottom: 12px;
}

.column {
	display: flex;
	flex-direction: column;
	flex: 0 0 auto;
	padding: 0 18px;

	&.first {
		padding-inline-start: 0;
	}
}

.round-name {
	margin: 0 0 8px;
	font-size: 0.9em;
	color: var(--color-text-maxcontrast);
	text-align: center;
}

.matches {
	display: flex;
	flex-direction: column;
	justify-content: space-around;
	flex: 1;
	gap: 12px;
}

.slot {
	position: relative;
	display: flex;
	align-items: center;
}

// Short connector stubs between rounds.
.column:not(.last) .slot::after,
.column:not(.first) .slot::before {
	content: '';
	position: absolute;
	top: 50%;
	width: 18px;
	border-top: 1px solid var(--color-border-dark);
}

.column:not(.last) .slot::after {
	inset-inline-end: -18px;
}

.column:not(.first) .slot::before {
	inset-inline-start: -18px;
}

.void {
	width: 220px;
	height: 62px;
}
</style>
