<template>
	<NcDialog :name="t('tournaments', 'Match result')"
		v-model:open="open"
		size="small"
		@closing="emit('close')">
		<form class="score-form" @submit.prevent="save(false)">
			<div v-for="side in ['a', 'b']" :key="side" class="side">
				<label :for="'score-' + side">{{ names[match[side]] }}</label>
				<input :id="'score-' + side"
					v-model="scores[side]"
					type="number"
					min="0"
					inputmode="numeric"
					required>
			</div>
			<p v-if="isDraw && !allowDraw" class="warning">
				{{ t('tournaments', 'Elimination matches need a winner.') }}
			</p>
			<NcNoteCard v-if="conflict" type="warning">
				{{ t('tournaments', 'Results of {n} later matches depend on this one and will be cleared.', { n: conflict }) }}
			</NcNoteCard>
		</form>
		<template #actions>
			<NcButton v-if="match.status === 'done'" variant="tertiary" @click="clear">
				{{ t('tournaments', 'Clear result') }}
			</NcButton>
			<NcButton @click="open = false">
				{{ t('tournaments', 'Cancel') }}
			</NcButton>
			<NcButton variant="primary" :disabled="!valid || saving" @click="save(!!conflict)">
				{{ conflict ? t('tournaments', 'Save and clear later results') : t('tournaments', 'Save') }}
			</NcButton>
		</template>
	</NcDialog>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { t } from '@nextcloud/l10n'
import { showError } from '@nextcloud/dialogs'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcDialog from '@nextcloud/vue/components/NcDialog'
import NcNoteCard from '@nextcloud/vue/components/NcNoteCard'
import { api, errorMessage } from '../api.js'

const props = defineProps({
	tournamentId: { type: Number, required: true },
	match: { type: Object, required: true },
	names: { type: Object, required: true },
})
const emit = defineEmits(['close', 'update'])
const open = ref(true)

const scores = reactive({
	a: props.match.scoreA ?? '',
	b: props.match.scoreB ?? '',
})
const saving = ref(false)
const conflict = ref(0)
const allowDraw = computed(() => props.match.bracket === 'RR')
const parsed = (v) => (v === '' || v === null ? NaN : Number(v))
const isDraw = computed(() => parsed(scores.a) === parsed(scores.b))
const valid = computed(() => {
	const a = parsed(scores.a)
	const b = parsed(scores.b)
	return Number.isInteger(a) && Number.isInteger(b) && a >= 0 && b >= 0 && (allowDraw.value || a !== b)
})

async function submit(body) {
	saving.value = true
	try {
		emit('update', await api.report(props.tournamentId, props.match.id, body))
	} catch (e) {
		if (e?.response?.status === 409) {
			conflict.value = e.response.data.ocs.data.matchIds.length
		} else {
			showError(errorMessage(e, t('tournaments', 'Could not save the result')))
		}
	} finally {
		saving.value = false
	}
}

function save(force) {
	if (!valid.value) {
		return
	}
	submit({ scoreA: parsed(scores.a), scoreB: parsed(scores.b), force })
}

const clear = () => submit({ scoreA: null, scoreB: null, force: !!conflict.value })
</script>

<style scoped lang="scss">
.score-form {
	display: flex;
	flex-direction: column;
	gap: 10px;
}

.side {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 12px;

	label {
		font-weight: bold;
		overflow: hidden;
		text-overflow: ellipsis;
	}

	input {
		width: 90px;
		text-align: end;
		font-size: 1.2em;
	}
}

.warning {
	color: var(--color-error-text, var(--color-error));
}
</style>
