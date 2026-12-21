<template>
	<fieldset class="options">
		<legend>{{ t('tournaments', 'Options') }}</legend>
		<NcCheckboxRadioSwitch v-if="format === 'single'"
			:model-value="modelValue.third_place"
			:disabled="disabled"
			@update:model-value="set('third_place', $event)">
			{{ t('tournaments', 'Play a third-place match') }}
		</NcCheckboxRadioSwitch>
		<NcCheckboxRadioSwitch v-if="format === 'double'"
			:model-value="modelValue.grand_final_reset"
			:disabled="disabled"
			@update:model-value="set('grand_final_reset', $event)">
			{{ t('tournaments', 'Grand-final reset: if the losers-bracket finalist wins, play a deciding match') }}
		</NcCheckboxRadioSwitch>
		<template v-if="format === 'round_robin'">
			<NcCheckboxRadioSwitch :model-value="modelValue.rr_legs === 2"
				:disabled="disabled"
				@update:model-value="set('rr_legs', $event ? 2 : 1)">
				{{ t('tournaments', 'Double round robin (everyone meets twice)') }}
			</NcCheckboxRadioSwitch>
			<div class="points">
				<NcTextField v-for="k in ['win', 'draw', 'loss']"
					:key="k"
					:model-value="String(modelValue.points[k])"
					:label="pointLabels[k]"
					:disabled="disabled"
					type="number"
					@update:model-value="setPoints(k, $event)" />
			</div>
		</template>
		<p v-if="format !== 'round_robin'" class="hint">
			{{ t('tournaments', 'Any number of participants works: the top seeds get byes when the field is not a power of two.') }}
		</p>
		<p v-else class="hint">
			{{ t('tournaments', 'With an odd number of participants, one sits out (a bye) each round.') }}
		</p>
	</fieldset>
</template>

<script setup>
import { t } from '@nextcloud/l10n'
import NcCheckboxRadioSwitch from '@nextcloud/vue/components/NcCheckboxRadioSwitch'
import NcTextField from '@nextcloud/vue/components/NcTextField'

const props = defineProps({
	modelValue: { type: Object, required: true },
	format: { type: String, required: true },
	disabled: { type: Boolean, default: false },
})
const emit = defineEmits(['update:modelValue'])

const pointLabels = {
	win: t('tournaments', 'Points for a win'),
	draw: t('tournaments', 'Points for a draw'),
	loss: t('tournaments', 'Points for a loss'),
}

function set(key, value) {
	emit('update:modelValue', { ...props.modelValue, [key]: value })
}
function setPoints(key, value) {
	const n = parseInt(value, 10)
	emit('update:modelValue', { ...props.modelValue, points: { ...props.modelValue.points, [key]: Number.isNaN(n) ? 0 : n } })
}
</script>

<style scoped>
.options legend {
	font-weight: bold;
	margin-bottom: 4px;
}

.points {
	display: grid;
	grid-template-columns: repeat(3, minmax(0, 1fr));
	gap: 8px;
	max-width: 480px;
}

.hint {
	color: var(--color-text-maxcontrast);
	margin-top: 6px;
}
</style>
