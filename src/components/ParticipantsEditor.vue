<template>
	<div class="participants">
		<div v-if="editable && !locked" class="add">
			<NcSelect v-model="picked"
				class="add-select"
				:input-label="t('tournaments', 'Add a Nextcloud user, group or team')"
				:placeholder="t('tournaments', 'Search…')"
				:options="results"
				:filterable="false"
				:loading="searching"
				label="displayName"
				:get-option-key="(o) => o.kind + ':' + o.ref"
				@search="search"
				@option:selected="addPicked">
				<template #option="o">
					<span class="option">
						<component :is="kindIcon(o.kind)" :size="18" />
						{{ o.displayName }}
						<span class="kind">{{ kindLabel(o.kind) }}</span>
					</span>
				</template>
			</NcSelect>
			<form class="guest" @submit.prevent="addGuest">
				<NcTextField v-model="guestName" :label="t('tournaments', 'Or type a name (guest or team)')" />
				<NcTextField v-model="guestMembers" :label="t('tournaments', 'Team members, comma separated (optional)')" />
				<NcButton type="submit" :disabled="!guestName.trim()">
					<template #icon>
						<Plus :size="20" />
					</template>
					{{ t('tournaments', 'Add') }}
				</NcButton>
			</form>
		</div>

		<div v-if="editable && !locked && sorted.length > 1" class="toolbar">
			<span class="hint">{{ t('tournaments', 'Seed 1 is the favourite. Top seeds get byes and meet late.') }}</span>
			<NcButton variant="tertiary" @click="shuffle">
				<template #icon>
					<Shuffle :size="20" />
				</template>
				{{ t('tournaments', 'Shuffle seeds') }}
			</NcButton>
		</div>

		<ol v-if="sorted.length" class="list">
			<li v-for="(p, i) in sorted" :key="p.id" class="row">
				<span class="seed">{{ p.seed }}</span>
				<component :is="kindIcon(p.kind)" :size="20" class="icon" :title="kindLabel(p.kind)" />
				<div class="who">
					<template v-if="editingId === p.id">
						<form class="rename" @submit.prevent="saveEdit(p)">
							<NcTextField v-model="editName" :label="t('tournaments', 'Name')" />
							<NcTextField v-if="p.kind === 'guest'" v-model="editMembers" :label="t('tournaments', 'Members, comma separated')" />
							<NcButton type="submit" variant="primary">
								{{ t('tournaments', 'Save') }}
							</NcButton>
							<NcButton @click="editingId = null">
								{{ t('tournaments', 'Cancel') }}
							</NcButton>
						</form>
					</template>
					<template v-else>
						<span class="name">{{ p.displayName }}</span>
						<span v-if="p.members.length" class="members">{{ p.members.join(', ') }}</span>
					</template>
				</div>
				<div v-if="editable && editingId !== p.id" class="row-actions">
					<NcButton v-if="!locked"
						variant="tertiary"
						:aria-label="t('tournaments', 'Move up')"
						:disabled="i === 0"
						@click="move(i, -1)">
						<template #icon>
							<ArrowUp :size="20" />
						</template>
					</NcButton>
					<NcButton v-if="!locked"
						variant="tertiary"
						:aria-label="t('tournaments', 'Move down')"
						:disabled="i === sorted.length - 1"
						@click="move(i, 1)">
						<template #icon>
							<ArrowDown :size="20" />
						</template>
					</NcButton>
					<NcButton variant="tertiary" :aria-label="t('tournaments', 'Rename')" @click="startEdit(p)">
						<template #icon>
							<Pencil :size="20" />
						</template>
					</NcButton>
					<NcButton v-if="!locked"
						variant="tertiary"
						:aria-label="t('tournaments', 'Remove')"
						@click="removeParticipant(p)">
						<template #icon>
							<Close :size="20" />
						</template>
					</NcButton>
				</div>
			</li>
		</ol>
		<p v-else class="hint">
			{{ t('tournaments', 'No participants yet.') }}
		</p>
	</div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { t } from '@nextcloud/l10n'
import { showError } from '@nextcloud/dialogs'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcSelect from '@nextcloud/vue/components/NcSelect'
import NcTextField from '@nextcloud/vue/components/NcTextField'
import Account from 'vue-material-design-icons/Account.vue'
import AccountGroup from 'vue-material-design-icons/AccountGroup.vue'
import AccountMultiple from 'vue-material-design-icons/AccountMultiple.vue'
import ArrowDown from 'vue-material-design-icons/ArrowDown.vue'
import ArrowUp from 'vue-material-design-icons/ArrowUp.vue'
import Close from 'vue-material-design-icons/Close.vue'
import AccountOutline from 'vue-material-design-icons/AccountOutline.vue'
import Pencil from 'vue-material-design-icons/Pencil.vue'
import Plus from 'vue-material-design-icons/Plus.vue'
import Shuffle from 'vue-material-design-icons/Shuffle.vue'
import { api, errorMessage } from '../api.js'

const props = defineProps({
	tournamentId: { type: Number, required: true },
	participants: { type: Array, required: true },
	editable: { type: Boolean, default: false },
	// Started tournaments: names can still be corrected, nothing else.
	locked: { type: Boolean, default: false },
})
const emit = defineEmits(['update'])

const sorted = computed(() => [...props.participants].sort((a, b) => a.seed - b.seed))
const picked = ref(null)
const results = ref([])
const searching = ref(false)
const guestName = ref('')
const guestMembers = ref('')
const editingId = ref(null)
const editName = ref('')
const editMembers = ref('')

const kindIcon = (k) => ({ user: Account, group: AccountGroup, team: AccountMultiple })[k] || AccountOutline
const kindLabel = (k) => ({
	user: t('tournaments', 'User'),
	group: t('tournaments', 'Group'),
	team: t('tournaments', 'Team'),
	guest: t('tournaments', 'Guest'),
})[k]
const splitMembers = (s) => s.split(',').map((x) => x.trim()).filter(Boolean)

let searchTimer = null
function search(q) {
	clearTimeout(searchTimer)
	searchTimer = setTimeout(async () => {
		searching.value = true
		try {
			const taken = new Set(props.participants.map((p) => p.kind + ':' + p.ref))
			results.value = (await api.search(q)).filter((o) => !taken.has(o.kind + ':' + o.ref))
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
		return true
	} catch (e) {
		showError(errorMessage(e, fallback))
		return false
	}
}

async function addPicked(o) {
	await call(() => api.addParticipant(props.tournamentId, { kind: o.kind, ref: o.ref }), t('tournaments', 'Could not add the participant'))
	picked.value = null
	results.value = []
}

async function addGuest() {
	const ok = await call(() => api.addParticipant(props.tournamentId, {
		kind: 'guest',
		displayName: guestName.value.trim(),
		members: splitMembers(guestMembers.value),
	}), t('tournaments', 'Could not add the participant'))
	if (ok) {
		guestName.value = ''
		guestMembers.value = ''
	}
}

function move(i, delta) {
	const order = sorted.value.map((p) => p.id)
	const [x] = order.splice(i, 1)
	order.splice(i + delta, 0, x)
	call(() => api.reorder(props.tournamentId, order), t('tournaments', 'Could not change the seeding'))
}

const shuffle = () => call(() => api.shuffle(props.tournamentId), t('tournaments', 'Could not shuffle'))
const removeParticipant = (p) => call(() => api.removeParticipant(props.tournamentId, p.id), t('tournaments', 'Could not remove the participant'))

function startEdit(p) {
	editingId.value = p.id
	editName.value = p.displayName
	editMembers.value = p.members.join(', ')
}

async function saveEdit(p) {
	const body = { displayName: editName.value.trim() }
	if (p.kind === 'guest') {
		body.members = splitMembers(editMembers.value)
	}
	if (await call(() => api.updateParticipant(props.tournamentId, p.id, body), t('tournaments', 'Could not rename'))) {
		editingId.value = null
	}
}
</script>

<style scoped lang="scss">
.add {
	display: flex;
	flex-direction: column;
	gap: 12px;
	margin-bottom: 16px;

	.add-select {
		width: 100%;
	}

	.guest {
		display: grid;
		grid-template-columns: 1fr 1fr auto;
		gap: 8px;
		align-items: end;
	}
}

@media (max-width: 700px) {
	.add .guest {
		grid-template-columns: 1fr;
	}
}

.option {
	display: flex;
	gap: 8px;
	align-items: center;

	.kind {
		color: var(--color-text-maxcontrast);
		font-size: 0.85em;
	}
}

.toolbar {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 8px;
	margin-bottom: 4px;
}

.hint {
	color: var(--color-text-maxcontrast);
}

.list {
	list-style: none;
	padding: 0;
	margin: 0;
}

.row {
	display: flex;
	align-items: center;
	gap: 10px;
	padding: 6px 4px;
	border-bottom: 1px solid var(--color-border);

	.seed {
		width: 2em;
		text-align: end;
		font-variant-numeric: tabular-nums;
		color: var(--color-text-maxcontrast);
	}

	.icon {
		color: var(--color-text-maxcontrast);
	}

	.who {
		flex: 1;
		min-width: 0;
		display: flex;
		flex-direction: column;
	}

	.members {
		color: var(--color-text-maxcontrast);
		font-size: 0.9em;
		overflow: hidden;
		text-overflow: ellipsis;
		white-space: nowrap;
	}

	.rename {
		display: flex;
		flex-wrap: wrap;
		gap: 8px;
		align-items: end;
	}

	.row-actions {
		display: flex;
	}
}
</style>
