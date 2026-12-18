package io.github.abjec125.amadeus.share.exceptions

import io.ktor.utils.io.CancellationException

class CancelledByUserException(val isRemote: Boolean) :
    CancellationException("Cancelled by user")