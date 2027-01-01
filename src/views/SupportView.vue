<template>
	<div class="support">
		<h2>{{ t('tournaments', 'Support the project') }}</h2>
		<p>{{ t('tournaments', 'Tournaments is free and open source. If you find it useful, you can support its development.') }}</p>
		<ul>
			<li v-for="link in SUPPORT_LINKS" :key="link.url">
				<a :href="link.url" target="_blank" rel="noopener noreferrer">
					<span class="name">{{ link.name }}</span>
					<span class="detail">{{ link.detail }}</span>
					<OpenInNew :size="20" />
				</a>
			</li>
		</ul>
	</div>
</template>

<script setup>
import { t } from '@nextcloud/l10n'
import OpenInNew from 'vue-material-design-icons/OpenInNew.vue'
import { SUPPORT_LINKS } from '../supportLinks.js'
</script>

<style scoped lang="scss">
.support {
	max-width: 600px;
	margin: 0 auto;
	// Clears the navigation toggle on narrow screens.
	padding: 60px 20px 20px;

	h2 {
		margin: 0 0 8px;
	}

	p {
		color: var(--color-text-maxcontrast);
	}

	ul {
		margin-top: 20px;
	}

	li + li {
		margin-top: 8px;
	}

	a {
		display: flex;
		align-items: center;
		gap: 12px;
		padding: 12px 16px;
		border: 1px solid var(--color-border-dark);
		border-radius: var(--border-radius-large);

		&:hover {
			background: var(--color-background-hover);
		}

		&:focus-visible {
			outline: 2px solid var(--color-main-text);
		}
	}
}

.name {
	font-weight: bold;
}

.detail {
	flex: 1;
	color: var(--color-text-maxcontrast);
	text-align: end;
}
</style>
