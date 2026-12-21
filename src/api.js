import axios from '@nextcloud/axios'
import { generateOcsUrl, generateUrl } from '@nextcloud/router'

const url = (path) => generateOcsUrl('apps/tournaments/api/v1' + path)
const data = (res) => res.data.ocs.data

export const api = {
	list: () => axios.get(url('/tournaments')).then(data),
	get: (id) => axios.get(url(`/tournaments/${id}`)).then(data),
	create: (body) => axios.post(url('/tournaments'), body).then(data),
	update: (id, body) => axios.put(url(`/tournaments/${id}`), body).then(data),
	remove: (id) => axios.delete(url(`/tournaments/${id}`)).then(data),
	start: (id) => axios.post(url(`/tournaments/${id}/start`)).then(data),
	reset: (id) => axios.post(url(`/tournaments/${id}/reset`)).then(data),
	addParticipant: (id, body) => axios.post(url(`/tournaments/${id}/participants`), body).then(data),
	updateParticipant: (id, pid, body) => axios.put(url(`/tournaments/${id}/participants/${pid}`), body).then(data),
	removeParticipant: (id, pid) => axios.delete(url(`/tournaments/${id}/participants/${pid}`)).then(data),
	reorder: (id, order) => axios.put(url(`/tournaments/${id}/seeding`), { order }).then(data),
	shuffle: (id) => axios.post(url(`/tournaments/${id}/shuffle`)).then(data),
	report: (id, mid, body) => axios.put(url(`/tournaments/${id}/matches/${mid}`), body).then(data),
	addShare: (id, body) => axios.post(url(`/tournaments/${id}/shares`), body).then(data),
	removeShare: (id, sid) => axios.delete(url(`/tournaments/${id}/shares/${sid}`)).then(data),
	enablePublic: (id) => axios.post(url(`/tournaments/${id}/public-link`)).then(data),
	disablePublic: (id) => axios.delete(url(`/tournaments/${id}/public-link`)).then(data),
	search: (q, teams = true) => axios.get(url('/search'), { params: { q, teams: teams ? 1 : 0 } }).then(data),
	publicView: (token) => axios.get(url(`/public/${token}`)).then(data),
}

/** The server's message for a failed request, or a generic one. */
export function errorMessage(e, fallback) {
	return e?.response?.data?.ocs?.data?.message || fallback
}

export const publicLink = (token) => window.location.origin + generateUrl(`/apps/tournaments/s/${token}`)

export const FORMAT_LABELS = {
	single: 'Single elimination',
	double: 'Double elimination',
	round_robin: 'Round robin',
}
