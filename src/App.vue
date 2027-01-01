<template>
	<NcContent app-name="tournaments">
		<NcAppNavigation :aria-label="t('tournaments', 'Tournaments')">
			<template #list>
				<NcAppNavigationNew :text="t('tournaments', 'New tournament')" @click="showNew = true">
					<template #icon>
						<Plus :size="20" />
					</template>
				</NcAppNavigationNew>
				<NcAppNavigationCaption v-if="mine.length" :name="t('tournaments', 'My tournaments')" />
				<NcAppNavigationItem v-for="item in mine"
					:key="item.id"
					:name="item.name"
					:active="item.id === selectedId"
					:href="'#/' + item.id">
					<template #icon>
						<Trophy :size="20" />
					</template>
					<template #counter>
						<span class="nav-status">{{ statusLabel(item.status) }}</span>
					</template>
				</NcAppNavigationItem>
				<NcAppNavigationCaption v-if="shared.length" :name="t('tournaments', 'Shared with me')" />
				<NcAppNavigationItem v-for="item in shared"
					:key="item.id"
					:name="item.name"
					:active="item.id === selectedId"
					:href="'#/' + item.id">
					<template #icon>
						<Trophy :size="20" />
					</template>
					<template #counter>
						<span class="nav-status">{{ statusLabel(item.status) }}</span>
					</template>
				</NcAppNavigationItem>
			</template>
			<template #footer>
				<ul class="nav-footer">
					<NcAppNavigationItem :name="t('tournaments', 'Support the project')"
						:active="showSupport"
						href="#/support">
						<template #icon>
							<HeartOutline :size="20" />
						</template>
					</NcAppNavigationItem>
				</ul>
			</template>
		</NcAppNavigation>

		<NcAppContent>
			<TournamentView v-if="selectedId"
				:key="selectedId"
				:id="selectedId"
				@changed="refresh"
				@deleted="onDeleted" />
			<SupportView v-else-if="showSupport" />
			<NcEmptyContent v-else-if="!loading"
				class="empty"
				:name="t('tournaments', 'No tournament selected')"
				:description="t('tournaments', 'Create a tournament or pick one from the list.')">
				<template #icon>
					<Trophy />
				</template>
				<template #action>
					<NcButton variant="primary" @click="showNew = true">
						{{ t('tournaments', 'New tournament') }}
					</NcButton>
				</template>
			</NcEmptyContent>
		</NcAppContent>

		<NewTournamentDialog v-if="showNew" @close="showNew = false" @created="onCreated" />
	</NcContent>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { t } from '@nextcloud/l10n'
import { showError } from '@nextcloud/dialogs'
import NcAppContent from '@nextcloud/vue/components/NcAppContent'
import NcAppNavigation from '@nextcloud/vue/components/NcAppNavigation'
import NcAppNavigationCaption from '@nextcloud/vue/components/NcAppNavigationCaption'
import NcAppNavigationItem from '@nextcloud/vue/components/NcAppNavigationItem'
import NcAppNavigationNew from '@nextcloud/vue/components/NcAppNavigationNew'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcContent from '@nextcloud/vue/components/NcContent'
import NcEmptyContent from '@nextcloud/vue/components/NcEmptyContent'
import HeartOutline from 'vue-material-design-icons/HeartOutline.vue'
import Plus from 'vue-material-design-icons/Plus.vue'
import Trophy from 'vue-material-design-icons/Trophy.vue'
import NewTournamentDialog from './components/NewTournamentDialog.vue'
import SupportView from './views/SupportView.vue'
import TournamentView from './views/TournamentView.vue'
import { api, errorMessage } from './api.js'

const items = ref([])
const loading = ref(true)
const showNew = ref(false)
const selectedId = ref(null)
const showSupport = ref(false)

const mine = computed(() => items.value.filter((i) => i.permission === 'owner'))
const shared = computed(() => items.value.filter((i) => i.permission !== 'owner'))

const statusLabel = (s) => ({
	draft: t('tournaments', 'Draft'),
	running: t('tournaments', 'Live'),
	finished: t('tournaments', 'Done'),
})[s] || s

// The selected tournament lives in the URL hash (#/12) so links and reloads keep it.
// The support page is #/support.
function readHash() {
	const m = window.location.hash.match(/^#\/(\d+)/)
	selectedId.value = m ? Number(m[1]) : null
	showSupport.value = window.location.hash === '#/support'
}
function select(id) {
	window.location.hash = `#/${id}`
}

async function refresh() {
	try {
		items.value = await api.list()
	} catch (e) {
		showError(errorMessage(e, t('tournaments', 'Could not load tournaments')))
	} finally {
		loading.value = false
	}
}

function onCreated(tournament) {
	showNew.value = false
	refresh()
	select(tournament.id)
}

function onDeleted() {
	window.location.hash = ''
	refresh()
}

onMounted(() => {
	readHash()
	window.addEventListener('hashchange', readHash)
	refresh()
})
onUnmounted(() => window.removeEventListener('hashchange', readHash))
</script>

<style scoped lang="scss">
.nav-status {
	font-size: 0.8em;
	color: var(--color-text-maxcontrast);
}

.nav-footer {
	padding: var(--app-navigation-padding, 8px);
}

.empty {
	margin-top: 20vh;
}
</style>
