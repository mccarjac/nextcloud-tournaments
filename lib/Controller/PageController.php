<?php

declare(strict_types=1);

namespace OCA\Tournaments\Controller;

use OCA\Tournaments\AppInfo\Application;
use OCA\Tournaments\Service\NotFound;
use OCA\Tournaments\Service\TournamentService;
use OCP\AppFramework\Controller;
use OCP\AppFramework\Http\Attribute\BruteForceProtection;
use OCP\AppFramework\Http\Attribute\FrontpageRoute;
use OCP\AppFramework\Http\Attribute\NoAdminRequired;
use OCP\AppFramework\Http\Attribute\NoCSRFRequired;
use OCP\AppFramework\Http\Attribute\PublicPage;
use OCP\AppFramework\Http\Template\PublicTemplateResponse;
use OCP\AppFramework\Http\TemplateResponse;
use OCP\AppFramework\Services\IInitialState;
use OCP\IRequest;
use OCP\Util;

class PageController extends Controller {
	public function __construct(
		IRequest $request,
		private TournamentService $service,
		private IInitialState $initialState,
	) {
		parent::__construct(Application::APP_ID, $request);
	}

	#[NoAdminRequired]
	#[NoCSRFRequired]
	#[FrontpageRoute(verb: 'GET', url: '/')]
	public function index(): TemplateResponse {
		Util::addScript(Application::APP_ID, 'tournaments-main');
		Util::addStyle(Application::APP_ID, 'tournaments-main');
		return new TemplateResponse(Application::APP_ID, 'main');
	}

	#[PublicPage]
	#[NoCSRFRequired]
	#[BruteForceProtection(action: 'tournaments_public')]
	#[FrontpageRoute(verb: 'GET', url: '/s/{token}')]
	public function public(string $token): TemplateResponse {
		try {
			$t = $this->service->getByToken($token);
		} catch (NotFound) {
			$r = new TemplateResponse('core', '404', [], TemplateResponse::RENDER_AS_GUEST);
			$r->setStatus(404);
			$r->throttle();
			return $r;
		}
		$this->initialState->provideInitialState('token', $token);
		Util::addScript(Application::APP_ID, 'tournaments-public');
		Util::addStyle(Application::APP_ID, 'tournaments-public');
		$r = new PublicTemplateResponse(Application::APP_ID, 'main');
		$r->setHeaderTitle($t->getName());
		return $r;
	}
}
