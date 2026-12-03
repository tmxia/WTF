package top.easelink.lcg.network

import java.io.IOException





open class NetworkException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause) {

    
    open class WafBlocked(message: String) : NetworkException(message)

    
    open class Blocked(open val alertMessage: String) : NetworkException(alertMessage)

    
    open class AntiScraping(message: String = "anti-scraping") : NetworkException(message)

    
    open class LoginRequired(message: String = "login required") : NetworkException(message)

    
    open class NotFound(message: String = "not found") : NetworkException(message)

    open class HttpError(val statusCode: Int, message: String) : NetworkException("HTTP $statusCode: $message")

    open class IoError(message: String, cause: Throwable?) : NetworkException(message, cause)

    open class TimeoutError(message: String, cause: Throwable? = null) : NetworkException(message, cause)

    open class ParseError(message: String, cause: Throwable? = null) : NetworkException(message, cause)
}
