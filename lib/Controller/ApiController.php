<?php

declare(strict_types=1);

namespace OCA\Tournaments\Controller;

use OCA\Tournaments\AppInfo\Application;
use OCA\Tournaments\Service\BadRequest;
use OCA\Tournaments\Service\Conflict;
use OCA\Tournaments\Service\DirectoryService;
use OCA\Tournaments\Service\Forbidden;
use OCA\Tournaments\Service\NotFound;
use OCA\Tournaments\Service\PermissionService as P;
use OCA\Tournaments\Service\TournamentService;
use OCP\AppFramework\Http;
use OCP\AppFramework\Http\Attribute\AnonRateLimit;
use OCP\AppFramework\Http\Attribute\ApiRoute;
use OCP\AppFramework\Http\Attribute\BruteForceProtection;
use OCP\AppFramework\Http\Attribute\NoAdminRequired;
use OCP\AppFramework\Http\Attribute\PublicPage;
use OCP\AppFramework\Http\DataResponse;
use OCP\AppFramework\OCSController;
use OCP\IRequest;
use Psr\Log\LoggerInterface;

class ApiController extends OCSController {
	public function __construct(
		IRequest $request,
		private ?string $userId,
		private TournamentService $service,
		private DirectoryService $directory,
		private P $perm,
		private LoggerInterface $logger,
	) {
		parent::__construct(Application::APP_ID, $request);
	}

	/** Runs $fn and maps service exceptions to HTTP statuses. */
	private function wrap(callable $fn): DataResponse {
		try {
			$out = $fn();
			return $out instanceof DataResponse ? $out : new DataResponse($out ?? []);
		} catch (NotFound $e) {
			return new DataResponse(['message' => $e->getMessage()], Http::STATUS_NOT_FOUND);
		} catch (Forbidden $e) {
			return new DataResponse(['message' => $e->getMessage()], Http::STATUS_FORBIDDEN);
		} catch (BadRequest $e) {
			return new DataResponse(['message' => $e->getMessage()], Http::STATUS_BAD_REQUEST);
		} catch (Conflict $e) {
			return new DataResponse(['message' => $e->getMessage(), 'matchIds' => $e->matchIds], Http::STATUS_CONFLICT);
		}
	}

	private function full(int $id, int $needed = P::VIEW): array {
		$t = $this->service->get($id, $this->userId, $needed);
		return $this->service->view($t, $this->perm->level($t, $this->userId));
	}

	// ---- tournaments ----

	#[NoAdminRequired]
	#[ApiRoute(verb: 'GET', url: '/api/v1/tournaments')]
	public function index(): DataResponse {
		return $this->wrap(fn () => $this->service->listFor($this->userId));
	}

	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/tournaments')]
	// The bracket format is sent as "type": OCS reserves the "format" parameter (json/xml).
	public function create(string $name = '', string $type = '', string $description = '', array $options = []): DataResponse {
		return $this->wrap(function () use ($name, $type, $description, $options) {
			$t = $this->service->create($this->userId, ['name' => $name, 'format' => $type, 'description' => $description, 'options' => $options]);
			return $this->full($t->getId());
		});
	}

	#[NoAdminRequired]
	#[ApiRoute(verb: 'GET', url: '/api/v1/tournaments/{id}')]
	public function show(int $id): DataResponse {
		return $this->wrap(fn () => $this->full($id));
	}

	#[NoAdminRequired]
	#[ApiRoute(verb: 'PUT', url: '/api/v1/tournaments/{id}')]
	public function update(int $id): DataResponse {
		return $this->wrap(function () use ($id) {
			$t = $this->service->get($id, $this->userId, P::EDIT);
			$params = $this->request->getParams();
			$data = array_intersect_key($params, array_flip(['name', 'description', 'options']));
			if (isset($params['type'])) {
				$data['format'] = $params['type'];
			}
			$this->service->update($t, $data);
			return $this->full($id);
		});
	}

	#[NoAdminRequired]
	#[ApiRoute(verb: 'DELETE', url: '/api/v1/tournaments/{id}')]
	public function destroy(int $id): DataResponse {
		return $this->wrap(function () use ($id) {
			$this->service->delete($this->service->get($id, $this->userId, P::OWNER));
			return [];
		});
	}

	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/tournaments/{id}/start')]
	public function start(int $id): DataResponse {
		return $this->wrap(function () use ($id) {
			$this->service->start($this->service->get($id, $this->userId, P::EDIT));
			return $this->full($id);
		});
	}

	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/tournaments/{id}/reset')]
	public function reset(int $id): DataResponse {
		return $this->wrap(function () use ($id) {
			$this->service->reset($this->service->get($id, $this->userId, P::EDIT));
			return $this->full($id);
		});
	}

	// ---- participants ----

	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/tournaments/{id}/participants')]
	public function addParticipant(int $id, string $kind = 'guest', ?string $ref = null, ?string $displayName = null, array $members = []): DataResponse {
		return $this->wrap(function () use ($id, $kind, $ref, $displayName, $members) {
			$t = $this->service->get($id, $this->userId, P::EDIT);
			$this->service->addParticipant($t, $this->userId, compact('kind', 'ref', 'displayName', 'members'));
			return $this->full($id);
		});
	}

	#[NoAdminRequired]
	#[ApiRoute(verb: 'PUT', url: '/api/v1/tournaments/{id}/participants/{pid}')]
	public function updateParticipant(int $id, int $pid): DataResponse {
		return $this->wrap(function () use ($id, $pid) {
			$t = $this->service->get($id, $this->userId, P::EDIT);
			$data = array_intersect_key($this->request->getParams(), array_flip(['displayName', 'members']));
			$this->service->updateParticipant($t, $pid, $data);
			return $this->full($id);
		});
	}

	#[NoAdminRequired]
	#[ApiRoute(verb: 'DELETE', url: '/api/v1/tournaments/{id}/participants/{pid}')]
	public function removeParticipant(int $id, int $pid): DataResponse {
		return $this->wrap(function () use ($id, $pid) {
			$this->service->removeParticipant($this->service->get($id, $this->userId, P::EDIT), $pid);
			return $this->full($id);
		});
	}

	#[NoAdminRequired]
	#[ApiRoute(verb: 'PUT', url: '/api/v1/tournaments/{id}/seeding')]
	public function reorder(int $id, array $order = []): DataResponse {
		return $this->wrap(function () use ($id, $order) {
			$this->service->reorder($this->service->get($id, $this->userId, P::EDIT), $order);
			return $this->full($id);
		});
	}

	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/tournaments/{id}/shuffle')]
	public function shuffle(int $id): DataResponse {
		return $this->wrap(function () use ($id) {
			$this->service->shuffle($this->service->get($id, $this->userId, P::EDIT));
			return $this->full($id);
		});
	}

	// ---- results ----

	#[NoAdminRequired]
	#[ApiRoute(verb: 'PUT', url: '/api/v1/tournaments/{id}/matches/{mid}')]
	public function report(int $id, int $mid, ?int $scoreA = null, ?int $scoreB = null, bool $force = false): DataResponse {
		return $this->wrap(function () use ($id, $mid, $scoreA, $scoreB, $force) {
			$t = $this->service->get($id, $this->userId, P::EDIT);
			$this->service->report($t, $mid, $scoreA, $scoreB, $force);
			return $this->full($id);
		});
	}

	// ---- sharing ----

	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/tournaments/{id}/shares')]
	public function addShare(int $id, string $type = 'user', string $with = '', string $permission = 'view'): DataResponse {
		return $this->wrap(function () use ($id, $type, $with, $permission) {
			$this->service->addShare($this->service->get($id, $this->userId, P::OWNER), $type, $with, $permission);
			return $this->full($id);
		});
	}

	#[NoAdminRequired]
	#[ApiRoute(verb: 'DELETE', url: '/api/v1/tournaments/{id}/shares/{sid}')]
	public function removeShare(int $id, int $sid): DataResponse {
		return $this->wrap(function () use ($id, $sid) {
			$this->service->removeShare($this->service->get($id, $this->userId, P::OWNER), $sid);
			return $this->full($id);
		});
	}

	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/tournaments/{id}/public-link')]
	public function enablePublic(int $id): DataResponse {
		return $this->wrap(function () use ($id) {
			$this->service->setPublicLink($this->service->get($id, $this->userId, P::OWNER), true);
			return $this->full($id);
		});
	}

	#[NoAdminRequired]
	#[ApiRoute(verb: 'DELETE', url: '/api/v1/tournaments/{id}/public-link')]
	public function disablePublic(int $id): DataResponse {
		return $this->wrap(function () use ($id) {
			$this->service->setPublicLink($this->service->get($id, $this->userId, P::OWNER), false);
			return $this->full($id);
		});
	}

	// ---- lookup ----

	#[NoAdminRequired]
	#[ApiRoute(verb: 'GET', url: '/api/v1/search')]
	public function search(string $q = '', bool $teams = true): DataResponse {
		return $this->wrap(fn () => $this->directory->search(trim($q), $this->userId, $teams));
	}

	#[PublicPage]
	#[AnonRateLimit(limit: 120, period: 60)]
	#[BruteForceProtection(action: 'tournaments_public')]
	#[ApiRoute(verb: 'GET', url: '/api/v1/public/{token}')]
	public function publicView(string $token): DataResponse {
		try {
			$t = $this->service->getByToken($token);
		} catch (NotFound) {
			$r = new DataResponse(['message' => 'Not found'], Http::STATUS_NOT_FOUND);
			$r->throttle();
			return $r;
		}
		return new DataResponse($this->service->view($t, P::VIEW, true));
	}
}
