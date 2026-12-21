<template>
	<div class="tournament">
		<NcLoadingIcon v-if="!data" :size="44" class="loading" />
		<template v-else>
			<header class="header">
				<div class="title">
					<h2>{{ tour.name }}</h2>
					<span class="chip" :class="'chip--' + tour.status">{{ statusLabel }}</span>
					<span class="meta">{{ formatLabel }} · {{ t('tournaments', '{n} participants', { n: data.participants.length }) }}</span>
				</div>
				<div class="buttons">
					<NcButton v-if="canEdit && tour.status === 'draft'"
						variant="primary"
						:disabled="data.participants.length < 2 || busy"
						@click="start">
						<template #icon>
							<Play :size="20" />
						</template>
						{{ t('tournaments', 'Start') }}
					</NcButton>
					<NcButton v-if="isOwner || tour.publicToken" @click="sidebar = !sidebar">
						<template #icon>
							<ShareVariant :size="20" />
						</template>
						{{ t('tournaments', 'Share') }}
					</NcButton>
					<NcActions v-if="canEdit">
						<NcActionButton v-if="tour.status !== 'draft'" close-after-click @click="confirmReset = true">
							<template #icon>
								<Restore :size="20" />
							</template>
							{{ t('tournaments', 'Back to draft') }}
						</NcActionButton>
						<NcActionButton v-if="isOwner" close-after-click @click="confirmDelete = true">
							<template #icon>
								<Delete :size="20" />
							</template>
							{{ t('tournaments', 'Delete tournament') }}
						</NcActionButton>
					</NcActions>
				</div>
			</header>
			<p v-if="tour.description" class="description">
				{{ tour.description }}
			</p>

			<NcNoteCard v-if="championName" type="success" class="champion">
				<Trophy :size="18" class="champion-icon" />
				{{ t('tournaments', 'Champion: {name}', { name: championName }) }}
			</NcNoteCard>

			<!-- Draft: set up participants and options -->
			<template v-if="tour.status === 'draft'">
				<NcNoteCard v-if="!canEdit" type="info">
					{{ t('tournaments', 'This tournament has not started yet.') }}
				</NcNoteCard>
				<div v-if="canEdit" class="block">
					<OptionsFields :model-value="tour.options"
						:format="tour.format"
						@update:model-value="saveOptions" />
				</div>
				<div class="block">
					<h3>{{ t('tournaments', 'Participants and seeding') }}</h3>
					<ParticipantsEditor :tournament-id="tour.id"
						:participants="data.participants"
						:editable="canEdit"
						@update="onUpdate" />
				</div>
			</template>

			<!-- Running or finished -->
			<template v-else>
				<div class="tabs" role="tablist">
					<button v-for="tab in tabs"
						:key="tab.id"
						role="tab"
						:aria-selected="activeTab === tab.id"
						:class="{ active: activeTab === tab.id }"
						@click="activeTab = tab.id">
						{{ tab.label }}
					</button>
				</div>
				<BracketView v-if="activeTab === 'bracket' && tour.format !== 'round_robin'"
					:matches="data.matches"
					:names="names"
					:format="tour.format"
					:editable="canEdit"
					@open="openMatch" />
				<RoundRobinView v-if="activeTab === 'bracket' && tour.format === 'round_robin'"
					:matches="data.matches"
					:names="names"
					:editable="canEdit"
					@open="openMatch" />
				<StandingsTable v-if="activeTab === 'standings'"
					:standings="data.standings"
					:names="names"
					:round-robin="tour.format === 'round_robin'" />
				<ParticipantsEditor v-if="activeTab === 'participants'"
					:tournament-id="tour.id"
					:participants="data.participants"
					:editable="canEdit"
					:locked="true"
					@update="onUpdate" />
			</template>
		</template>

		<ScoreDialog v-if="match"
			:tournament-id="id"
			:match="match"
			:names="names"
			@close="match = null"
			@update="(d) => { match = null; onUpdate(d) }" />

		<template v-if="data">
		<NcDialog v-model:open="confirmReset"
			:name="t('tournaments', 'Back to draft?')"
			:message="t('tournaments', 'All matches and results will be deleted so you can change participants or options.')"
			:buttons="[
				{ label: t('tournaments', 'Cancel'), callback: () => { confirmReset = false } },
				{ label: t('tournaments', 'Delete results'), variant: 'error', callback: reset },
			]" />

		<NcDialog v-model:open="confirmDelete"
			:name="t('tournaments', 'Delete tournament?')"
			:message="t('tournaments', '{name} and all its results will be deleted.', { name: tour.name })"
			:buttons="[
				{ label: t('tournaments', 'Cancel'), callback: () => { confirmDelete = false } },
				{ label: t('tournaments', 'Delete'), variant: 'error', callback: remove },
			]" />
		</template>

		<!-- NcAppSidebar must be a direct child of NcContent to lay out as a sidebar. -->
		<Teleport to="#content-vue">
			<ShareSidebar v-if="sidebar && data"
				:tournament="tour"
				:shares="data.shares || []"
				:is-owner="isOwner"
				@close="sidebar = false"
				@update="onUpdate" />
		</Teleport>
	</div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { t } from '@nextcloud/l10n'
import { showError } from '@nextcloud/dialogs'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcDialog from '@nextcloud/vue/components/NcDialog'
import NcLoadingIcon from '@nextcloud/vue/components/NcLoadingIcon'
import NcNoteCard from '@nextcloud/vue/components/NcNoteCard'
import Delete from 'vue-material-design-icons/Delete.vue'
import Play from 'vue-material-design-icons/Play.vue'
import Restore from 'vue-material-design-icons/Restore.vue'
import ShareVariant from 'vue-material-design-icons/ShareVariant.vue'
import Trophy from 'vue-material-design-icons/Trophy.vue'
import BracketView from '../components/BracketView.vue'
import OptionsFields from '../components/OptionsFields.vue'
import ParticipantsEditor from '../components/ParticipantsEditor.vue'
import RoundRobinView from '../components/RoundRobinView.vue'
import ScoreDialog from '../components/ScoreDialog.vue'
import ShareSidebar from '../components/ShareSidebar.vue'
import StandingsTable from '../components/StandingsTable.vue'
import { api, errorMessage, FORMAT_LABELS } from '../api.js'

const props = defineProps({ id: { type: Number, required: true } })
const emit = defineEmits(['changed', 'deleted'])

const data = ref(null)
const busy = ref(false)
const match = ref(null)
const sidebar = ref(false)
const confirmReset = ref(false)
const confirmDelete = ref(false)
const activeTab = ref('bracket')

const tour = computed(() => data.value?.tournament)
const isOwner = computed(() => tour.value?.permission === 'owner')
const canEdit = computed(() => ['owner', 'edit'].includes(tour.value?.permission))
const names = computed(() => Object.fromEntries((data.value?.participants || []).map((p) => [p.id, p.displayName])))
const championName = computed(() => data.value?.champion ? names.value[data.value.champion] : null)
const formatLabel = computed(() => t('tournaments', FORMAT_LABELS[tour.value?.format] || ''))
const statusLabel = computed(() => ({
	draft: t('tournaments', 'Draft'),
	running: t('tournaments', 'In progress'),
	finished: t('tournaments', 'Finished'),
})[tour.value?.status])
const tabs = computed(() => [
	{ id: 'bracket', label: tour.value?.format === 'round_robin' ? t('tournaments', 'Schedule') : t('tournaments', 'Bracket') },
	{ id: 'standings', label: t('tournaments', 'Standings') },
	{ id: 'participants', label: t('tournaments', 'Participants') },
])

async function load() {
	try {
		data.value = await api.get(props.id)
	} catch (e) {
		showError(errorMessage(e, t('tournaments', 'Could not load the tournament')))
		emit('deleted')
	}
}

function onUpdate(d) {
	data.value = d
	emit('changed')
}

async function run(fn, fallback) {
	busy.value = true
	try {
		onUpdate(await fn())
	} catch (e) {
		showError(errorMessage(e, fallback))
	} finally {
		busy.value = false
	}
}

const start = () => run(() => api.start(props.id), t('tournaments', 'Could not start the tournament'))
const saveOptions = (options) => run(() => api.update(props.id, { options }), t('tournaments', 'Could not save the options'))
async function reset() {
	confirmReset.value = false
	activeTab.value = 'bracket'
	await run(() => api.reset(props.id), t('tournaments', 'Could not reset the tournament'))
}
async function remove() {
	confirmDelete.value = false
	try {
		await api.remove(props.id)
		emit('deleted')
	} catch (e) {
		showError(errorMessage(e, t('tournaments', 'Could not delete the tournament')))
	}
}

function openMatch(m) {
	if (canEdit.value && ['ready', 'done'].includes(m.status)) {
		match.value = m
	}
}

// Pick up results entered by other editors.
let timer = null
onMounted(() => {
	load()
	timer = setInterval(() => {
		if (!match.value && !document.hidden && tour.value?.status === 'running') {
			load()
		}
	}, 20000)
})
onUnmounted(() => clearInterval(timer))
</script>

<style scoped lang="scss">
.tournament {
	padding: 8px 20px 40px 52px;
	min-width: 0;
}

.loading {
	margin-top: 20vh;
}

.header {
	display: flex;
	flex-wrap: wrap;
	align-items: center;
	justify-content: space-between;
	gap: 8px;
	min-height: 52px;

	.title {
		display: flex;
		flex-wrap: wrap;
		align-items: baseline;
		gap: 4px 12px;
	}

	h2 {
		margin: 0;
	}

	.buttons {
		display: flex;
		gap: 8px;
		align-items: center;
	}
}

.meta,
.description {
	color: var(--color-text-maxcontrast);
}

.description {
	white-space: pre-wrap;
	margin-top: 4px;
}

.chip {
	padding: 2px 10px;
	border-radius: var(--border-radius-pill);
	font-size: 0.85em;
	background: var(--color-background-dark);

	&--running {
		background: var(--color-primary-element-light);
		color: var(--color-primary-element-light-text);
	}

	&--finished {
		background: var(--color-success);
		color: var(--color-success-text, #fff);
	}
}

.champion {
	max-width: 600px;
	font-weight: bold;

	.champion-icon {
		display: inline-flex;
		vertical-align: middle;
	}
}

.block {
	margin-top: 20px;
	max-width: 720px;

	h3 {
		margin: 0 0 8px;
	}

	:deep(fieldset) {
		margin: 0;
	}
}

.tabs {
	display: flex;
	gap: 4px;
	margin: 16px 0;
	border-bottom: 1px solid var(--color-border);

	button {
		background: none;
		border: none;
		border-bottom: 3px solid transparent;
		border-radius: 0;
		padding: 8px 14px;
		margin: 0;
		color: var(--color-text-maxcontrast);
		cursor: pointer;

		&.active {
			color: var(--color-main-text);
			border-bottom-color: var(--color-primary-element);
			font-weight: bold;
		}
	}
}
</style>
