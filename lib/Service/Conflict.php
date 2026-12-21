<?php

declare(strict_types=1);

namespace OCA\Tournaments\Service;

/** A result change would overwrite later results; the client must confirm with force. */
class Conflict extends \RuntimeException {
	/** @param list<int> $matchIds */
	public function __construct(string $message, public readonly array $matchIds) {
		parent::__construct($message);
	}
}
