package validators.controllers

import org.apache.pekko.http.scaladsl.model.StatusCodes
import org.apache.pekko.http.scaladsl.server.{Directive0, Directives}

import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest

trait ApiKeyValidator extends Directives with BaseValidator {
  def validateApiKey: Directive0 = {
    headerValueByName("apiKey").flatMap { apiKey =>
      // Constant-time comparison so response timing does not leak the key
      if (
        apiKey.nonEmpty && MessageDigest.isEqual(
          configuration.appConfig.apiKey.getBytes(UTF_8),
          apiKey.getBytes(UTF_8)
        )
      ) {
        pass
      } else {
        complete(StatusCodes.Unauthorized, "apiKey is invalid")
      }
    }
  }
}
