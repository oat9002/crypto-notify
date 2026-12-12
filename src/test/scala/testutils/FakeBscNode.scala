package testutils

import io.circe.Json
import io.circe.parser.parse
import org.web3j.abi.TypeEncoder
import org.web3j.abi.datatypes.Type
import org.web3j.crypto.Hash
import org.web3j.protocol.Service

import java.io.{ByteArrayInputStream, IOException, InputStream}
import java.nio.charset.StandardCharsets.UTF_8
import java.util.concurrent.ConcurrentLinkedQueue
import scala.jdk.CollectionConverters.*

/** An eth_call made to the fake node: the contract, the 4-byte selector and the encoded arguments.
  */
final case class EthCall(to: String, selector: String, arguments: String)

/** A JSON-RPC node that answers eth_call by contract address and function signature, so the real
  * web3j contract wrappers and ABI decoding run against it.
  *
  * `respond` gets the contract address (lowercase) and the function signature, e.g.
  * "userInfo(address)", and returns the ABI-encoded result (Right) or a JSON-RPC error message
  * (Left). Calls it has no answer for fail with an IOException, as when the node is unreachable.
  */
class FakeBscNode(respond: PartialFunction[(String, String), Either[String, String]])
    extends Service(false) {
  private val received = ConcurrentLinkedQueue[EthCall]()
  private val signatures = List(
    "userInfo(address)",
    "getUserInfo(address)",
    "getPricePerFullShare()"
  ).map(sig => Hash.sha3String(sig).substring(0, 10) -> sig).toMap

  def calls: List[EthCall] = received.asScala.toList

  override protected def performIO(payload: String): InputStream = {
    val request = parse(payload).toTry.get.hcursor
    val id = request.downField("id").focus.getOrElse(Json.Null)
    val method = request.downField("method").as[String].toTry.get

    if (method != "eth_call") throw IOException(s"unsupported method $method")

    val call = request.downField("params").downArray
    val to = call.downField("to").as[String].toTry.get.toLowerCase
    val data = call.downField("data").as[String].toTry.get
    val selector = data.take(10)
    received.add(EthCall(to, selector, data.drop(10)))

    val answer = signatures
      .get(selector)
      .map(to -> _)
      .flatMap(respond.lift)
      .getOrElse(throw IOException(s"no answer for $to $selector"))
    val body = answer match {
      case Right(result) => Json.obj("result" -> Json.fromString(result))
      case Left(message) =>
        Json.obj(
          "error" -> Json.obj("code" -> Json.fromInt(-32000), "message" -> Json.fromString(message))
        )
    }

    ByteArrayInputStream(
      Json
        .obj("jsonrpc" -> Json.fromString("2.0"), "id" -> id)
        .deepMerge(body)
        .noSpaces
        .getBytes(UTF_8)
    )
  }

  override def close(): Unit = ()
}

object FakeBscNode {
  def encode(values: Type[?]*): String = "0x" + values.map(TypeEncoder.encode).mkString
}
