<template>
	<div class="public-tournament">
		<NcLoadingIcon v-if="!data && !error" :size="44" />
		<NcEmptyContent v-else-if="error" :name="t('tournaments', 'This tournament is not available')" />
		<template v-else>
			<h2>{{ tour.name }}</h2>
			<p class="meta">
				{{ formatLabel }} · {{ statusLabel }}
			</p>
			<p v-if="tour.description" class="description">
				{{ tour.description }}
			</p>
			<NcNoteCard v-if="championName" type="success">
				{{ t('tournaments', 'Champion: {name}', { name: championName }) }}
			</NcNoteCard>
			<template v-if="tour.status === 'draft'">
				<h3>{{ t('tournaments', 'Participants') }}</h3>
				<ol>
					<li v-for="p in sortedParticipants" :key="p.id">
						{{ p.displayName }}
						<span v-if="p.members.length" class="members">({{ p.members.join(', ') }})</span>
					</li>
				</ol>
			</template>
			<template v-else>
				<h3>{{ t('tournaments', 'Standings') }}</h3>
				<StandingsTable :standings="data.standings" :names="names" :round-robin="tour.format === 'round_robin'" />
				<h3>{{ tour.format === 'round_robin' ? t('tournaments', 'Schedule') : t('tournaments', 'Bracket') }}</h3>
				<RoundRobinView v-if="tour.format === 'round_robin'" :matches="data.matches" :names="names" />
				<BracketView v-else :matches="data.matches" :names="names" :format="tour.format" />
			</template>
		</template>
	</div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { loadState } from '@nextcloud/initial-state'
import { t } from '@nextcloud/l10n'
import NcEmptyContent from '@nextcloud/vue/components/NcEmptyContent'
import NcLoadingIcon from '@nextcloud/vue/components/NcLoadingIcon'
import NcNoteCard from '@nextcloud/vue/components/NcNoteCard'
import BracketView from './components/BracketView.vue'
import RoundRobinView from './components/RoundRobinView.vue'
import StandingsTable from './components/StandingsTable.vue'
import { api, FORMAT_LABELS } from './api.js'

const token = loadState('tournaments', 'token')
const data = ref(null)
const error = ref(false)

const tour = computed(() => data.value?.tournament)
const names = computed(() => Object.fromEntries((data.value?.participants || []).map((p) => [p.id, p.displayName])))
const sortedParticipants = computed(() => [...(data.value?.participants || [])].sort((a, b) => a.seed - b.seed))
const championName = computed(() => data.value?.champion ? names.value[data.value.champion] : null)
const formatLabel = computed(() => t('tournaments', FORMAT_LABELS[tour.value?.format] || ''))
const statusLabel = computed(() => ({
	draft: t('tournaments', 'Not started'),
	running: t('tournaments', 'In progress'),
	finished: t('tournaments', 'Finished'),
})[tour.value?.status])

async function load() {
	try {
		data.value = await api.publicView(token)
	} catch (e) {
		error.value = true
	}
}

let timer = null
onMounted(() => {
	load()
	timer = setInterval(() => !document.hidden && tour.value?.status === 'running' && load(), 30000)
})
onUnmounted(() => clearInterval(timer))
</script>

<style scoped lang="scss">
.public-tournament {
	margin: 0 auto 100px;
	padding: 20px 24px;
	width: min(1400px, calc(100% - 24px));
	overflow-x: auto;
	color: var(--color-main-text);
	background: var(--color-main-background);
	border-radius: var(--border-radius-container-large, 12px);
	box-shadow: 0 0 10px var(--color-box-shadow);

	h3 {
		margin: 20px 0 8px;
	}
}

.meta,
.members,
.description {
	color: var(--color-text-maxcontrast);
}

.description {
	white-space: pre-wrap;
}
</style>
