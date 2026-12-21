<template>
	<div class="rr">
		<div v-for="round in rounds" :key="round.round" class="round">
			<h3>
				{{ t('tournaments', 'Round {r}', { r: round.round }) }}
				<span v-if="round.done" class="done">✓</span>
			</h3>
			<div class="cards">
				<MatchCard v-for="m in round.matches"
					:key="m.id"
					:match="m"
					:names="names"
					:editable="editable"
					@open="emit('open', $event)" />
			</div>
			<p v-for="b in round.byes" :key="b.id" class="bye">
				{{ t('tournaments', '{name} sits out this round', { name: names[b.winner] ?? '?' }) }}
			</p>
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
	editable: { type: Boolean, default: false },
})
const emit = defineEmits(['open'])

const rounds = computed(() => {
	const map = new Map()
	for (const m of props.matches) {
		if (!map.has(m.round)) {
			map.set(m.round, { round: m.round, matches: [], byes: [] })
		}
		map.get(m.round)[m.status === 'bye' ? 'byes' : 'matches'].push(m)
	}
	return [...map.values()]
		.sort((a, b) => a.round - b.round)
		.map((r) => ({ ...r, done: r.matches.every((m) => m.status === 'done') }))
})
</script>

<style scoped lang="scss">
.round {
	margin-bottom: 20px;

	h3 {
		margin: 0 0 8px;
		font-size: 1em;
	}

	.done {
		color: var(--color-success-text, var(--color-success));
		font-weight: bold;
	}
}

.cards {
	display: flex;
	flex-wrap: wrap;
	gap: 12px;
}

.bye {
	margin-top: 6px;
	color: var(--color-text-maxcontrast);
	font-style: italic;
}
</style>
