<template>
	<component :is="clickable ? 'button' : 'div'"
		class="match"
		:class="['match--' + match.status, { clickable }]"
		:title="clickable ? t('tournaments', 'Enter result') : undefined"
		@click="clickable && emit('open', match)">
		<span v-if="number" class="number">{{ number }}</span>
		<div v-for="side in ['a', 'b']"
			:key="side"
			class="side"
			:class="{ winner: isWinner(side), loser: isLoser(side), placeholder: !match[side] }">
			<span class="name">{{ label(side) }}</span>
			<span class="score">{{ score(side) }}</span>
		</div>
	</component>
</template>

<script setup>
import { computed } from 'vue'
import { t } from '@nextcloud/l10n'

const props = defineProps({
	match: { type: Object, required: true },
	names: { type: Object, required: true },
	numbers: { type: Object, default: () => ({}) },
	editable: { type: Boolean, default: false },
})
const emit = defineEmits(['open'])

const number = computed(() => props.numbers[props.match.key])
const clickable = computed(() => props.editable && ['ready', 'done'].includes(props.match.status))

function label(side) {
	const m = props.match
	if (m[side]) {
		return props.names[m[side]] ?? '?'
	}
	if (m[side + 'Empty']) {
		return t('tournaments', 'Bye')
	}
	const from = m[side + 'From']
	if (from) {
		const [key, type] = from.split(':')
		const n = props.numbers[key]
		if (type === 'reset') {
			return t('tournaments', 'If needed')
		}
		if (n) {
			return type === 'lose'
				? t('tournaments', 'Loser of {n}', { n })
				: t('tournaments', 'Winner of {n}', { n })
		}
	}
	return t('tournaments', 'To be decided')
}

function score(side) {
	const v = props.match['score' + side.toUpperCase()]
	return v === null || v === undefined ? '' : v
}

const isWinner = (side) => props.match.winner && props.match[side] === props.match.winner
const isLoser = (side) => props.match.status === 'done' && props.match.winner && props.match[side] && props.match[side] !== props.match.winner
</script>

<style scoped lang="scss">
.match {
	position: relative;
	display: flex;
	flex-direction: column;
	width: 220px;
	padding: 0;
	margin: 0;
	text-align: start;
	font: inherit;
	color: var(--color-main-text);
	background: var(--color-main-background);
	border: 1px solid var(--color-border-dark);
	border-radius: var(--border-radius-large);
	overflow: hidden;

	&.clickable {
		cursor: pointer;

		&:hover,
		&:focus-visible {
			border-color: var(--color-primary-element);
			box-shadow: 0 0 0 1px var(--color-primary-element);
		}
	}

	&--ready {
		border-color: var(--color-primary-element);
	}

	&--bye {
		opacity: 0.55;
		border-style: dashed;
	}

	&--pending {
		background: var(--color-background-hover);
	}
}

.number {
	position: absolute;
	top: -1px;
	inset-inline-start: -1px;
	font-size: 0.7em;
	padding: 0 5px;
	border-end-end-radius: var(--border-radius);
	background: var(--color-background-dark);
	color: var(--color-text-maxcontrast);
	line-height: 1.5;
}

.side {
	display: flex;
	justify-content: space-between;
	gap: 8px;
	padding: 5px 10px 5px 26px;
	min-height: 30px;
	align-items: center;

	& + .side {
		border-top: 1px solid var(--color-border);
	}

	.name {
		overflow: hidden;
		text-overflow: ellipsis;
		white-space: nowrap;
	}

	.score {
		font-variant-numeric: tabular-nums;
		font-weight: bold;
		min-width: 1.5em;
		text-align: end;
	}

	&.winner {
		font-weight: bold;

		.score {
			color: var(--color-success-text, var(--color-success));
		}
	}

	&.loser {
		color: var(--color-text-maxcontrast);
	}

	&.placeholder .name {
		font-style: italic;
		color: var(--color-text-maxcontrast);
	}
}
</style>
