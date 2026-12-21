<template>
	<NcDialog :name="t('tournaments', 'New tournament')"
		v-model:open="open"
		size="normal"
		@closing="emit('close')">
		<form class="new-form" @submit.prevent="create">
			<NcTextField v-model="name"
				:label="t('tournaments', 'Name')"
				:placeholder="t('tournaments', 'Spring cornhole cup')"
				required />
			<NcTextArea v-model="description"
				:label="t('tournaments', 'Description (optional)')"
				resize="vertical" />
			<fieldset>
				<legend>{{ t('tournaments', 'Format') }}</legend>
				<NcCheckboxRadioSwitch v-for="(label, key) in formats"
					:key="key"
					v-model="type"
					:value="key"
					type="radio"
					name="format">
					{{ label }}
				</NcCheckboxRadioSwitch>
			</fieldset>
			<OptionsFields v-model="options" :format="type" />
		</form>
		<template #actions>
			<NcButton @click="open = false">
				{{ t('tournaments', 'Cancel') }}
			</NcButton>
			<NcButton variant="primary" :disabled="!name.trim() || saving" @click="create">
				{{ t('tournaments', 'Create') }}
			</NcButton>
		</template>
	</NcDialog>
</template>

<script setup>
import { ref } from 'vue'
import { t } from '@nextcloud/l10n'
import { showError } from '@nextcloud/dialogs'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcCheckboxRadioSwitch from '@nextcloud/vue/components/NcCheckboxRadioSwitch'
import NcDialog from '@nextcloud/vue/components/NcDialog'
import NcTextArea from '@nextcloud/vue/components/NcTextArea'
import NcTextField from '@nextcloud/vue/components/NcTextField'
import OptionsFields from './OptionsFields.vue'
import { api, errorMessage } from '../api.js'

const emit = defineEmits(['close', 'created'])
const open = ref(true)

const formats = {
	single: t('tournaments', 'Single elimination'),
	double: t('tournaments', 'Double elimination'),
	round_robin: t('tournaments', 'Round robin'),
}
const name = ref('')
const description = ref('')
const type = ref('single')
const options = ref({
	third_place: false,
	grand_final_reset: true,
	rr_legs: 1,
	points: { win: 3, draw: 1, loss: 0 },
})
const saving = ref(false)

async function create() {
	if (!name.value.trim()) {
		return
	}
	saving.value = true
	try {
		const data = await api.create({
			name: name.value,
			description: description.value,
			type: type.value,
			options: options.value,
		})
		emit('created', data.tournament)
	} catch (e) {
		showError(errorMessage(e, t('tournaments', 'Could not create the tournament')))
	} finally {
		saving.value = false
	}
}
</script>

<style scoped>
.new-form {
	display: flex;
	flex-direction: column;
	gap: 12px;
	padding-bottom: 8px;
}

fieldset legend {
	font-weight: bold;
	margin-bottom: 4px;
}
</style>
