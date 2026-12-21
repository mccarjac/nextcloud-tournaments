<template>
	<NcAppSidebar :name="t('tournaments', 'Share')"
		:subname="tournament.name"
		@close="emit('close')">
		<div class="share">
			<template v-if="isOwner">
				<h3>{{ t('tournaments', 'People and groups') }}</h3>
				<p class="hint">
					{{ t('tournaments', 'Viewers can follow the tournament. Editors can also manage participants and enter results.') }}
				</p>
				<div class="add">
					<NcSelect v-model="picked"
						:input-label="t('tournaments', 'Share with a user or group')"
						:placeholder="t('tournaments', 'Search…')"
						:options="results"
						:filterable="false"
						:loading="searching"
						label="displayName"
						:get-option-key="(o) => o.kind + ':' + o.ref"
						@search="search" />
					<div class="add-row">
						<NcCheckboxRadioSwitch v-model="permission" value="view" type="radio" name="perm">
							{{ t('tournaments', 'Can view') }}
						</NcCheckboxRadioSwitch>
						<NcCheckboxRadioSwitch v-model="permission" value="edit" type="radio" name="perm">
							{{ t('tournaments', 'Can edit') }}
						</NcCheckboxRadioSwitch>
						<NcButton variant="primary" :disabled="!picked" @click="add">
							{{ t('tournaments', 'Share') }}
						</NcButton>
					</div>
				</div>
				<ul class="list">
					<li v-for="s in shares" :key="s.id">
						<component :is="s.type === 'group' ? AccountGroup : Account" :size="20" />
						<span class="who">{{ s.displayName }}</span>
						<span class="perm">{{ s.permission === 'edit' ? t('tournaments', 'Can edit') : t('tournaments', 'Can view') }}</span>
						<NcButton variant="tertiary" :aria-label="t('tournaments', 'Stop sharing')" @click="removeShare(s)">
							<template #icon>
								<Close :size="20" />
							</template>
						</NcButton>
					</li>
				</ul>
			</template>

			<h3>{{ t('tournaments', 'Public link') }}</h3>
			<p class="hint">
				{{ t('tournaments', 'Anyone with the link can see the bracket and standings without logging in. They cannot change anything.') }}
			</p>
			<template v-if="tournament.publicToken">
				<div class="link">
					<input :value="link" readonly @focus="$event.target.select()">
					<NcButton :aria-label="t('tournaments', 'Copy link')" @click="copy">
						<template #icon>
							<ContentCopy :size="20" />
						</template>
					</NcButton>
				</div>
				<NcButton v-if="isOwner" variant="tertiary" @click="togglePublic(false)">
					{{ t('tournaments', 'Remove public link') }}
				</NcButton>
			</template>
			<NcButton v-else-if="isOwner" @click="togglePublic(true)">
				{{ t('tournaments', 'Create public link') }}
			</NcButton>
		</div>
	</NcAppSidebar>
</template>

<script setup>
import { computed, ref } from 'vue'
import { t } from '@nextcloud/l10n'
import { showError, showSuccess } from '@nextcloud/dialogs'
import NcAppSidebar from '@nextcloud/vue/components/NcAppSidebar'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcCheckboxRadioSwitch from '@nextcloud/vue/components/NcCheckboxRadioSwitch'
import NcSelect from '@nextcloud/vue/components/NcSelect'
import Account from 'vue-material-design-icons/Account.vue'
import AccountGroup from 'vue-material-design-icons/AccountGroup.vue'
import Close from 'vue-material-design-icons/Close.vue'
import ContentCopy from 'vue-material-design-icons/ContentCopy.vue'
import { api, errorMessage, publicLink } from '../api.js'

const props = defineProps({
	tournament: { type: Object, required: true },
	shares: { type: Array, required: true },
	isOwner: { type: Boolean, default: false },
})
const emit = defineEmits(['close', 'update'])

const picked = ref(null)
const results = ref([])
const searching = ref(false)
const permission = ref('view')
const link = computed(() => publicLink(props.tournament.publicToken))

let timer = null
function search(q) {
	clearTimeout(timer)
	timer = setTimeout(async () => {
		searching.value = true
		try {
			// Teams cannot be share targets: only users and groups.
			results.value = (await api.search(q, false))
				.filter((o) => o.kind === 'user' || o.kind === 'group')
				.filter((o) => !(o.kind === 'user' && o.ref === props.tournament.owner))
		} catch (e) {
			results.value = []
		} finally {
			searching.value = false
		}
	}, 250)
}

async function call(fn, fallback) {
	try {
		emit('update', await fn())
	} catch (e) {
		showError(errorMessage(e, fallback))
	}
}

async function add() {
	await call(() => api.addShare(props.tournament.id, {
		type: picked.value.kind,
		with: picked.value.ref,
		permission: permission.value,
	}), t('tournaments', 'Could not share'))
	picked.value = null
}

const removeShare = (s) => call(() => api.removeShare(props.tournament.id, s.id), t('tournaments', 'Could not stop sharing'))
const togglePublic = (on) => call(() => (on ? api.enablePublic : api.disablePublic)(props.tournament.id), t('tournaments', 'Could not change the public link'))

async function copy() {
	try {
		await navigator.clipboard.writeText(link.value)
		showSuccess(t('tournaments', 'Link copied'))
	} catch (e) {
		showError(t('tournaments', 'Could not copy the link'))
	}
}
</script>

<style scoped lang="scss">
.share {
	padding: 0 12px 20px;

	h3 {
		margin: 16px 0 4px;
	}
}

.hint {
	color: var(--color-text-maxcontrast);
	margin-bottom: 8px;
}

.add-row {
	display: flex;
	flex-wrap: wrap;
	align-items: center;
	gap: 4px 12px;
	margin-top: 8px;
}

.list {
	margin-top: 12px;

	li {
		display: flex;
		align-items: center;
		gap: 8px;
		padding: 4px 0;
	}

	.who {
		flex: 1;
		overflow: hidden;
		text-overflow: ellipsis;
	}

	.perm {
		color: var(--color-text-maxcontrast);
		font-size: 0.9em;
	}
}

.link {
	display: flex;
	gap: 8px;
	margin-bottom: 8px;

	input {
		flex: 1;
	}
}
</style>
