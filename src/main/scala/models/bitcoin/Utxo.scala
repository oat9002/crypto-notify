package models.bitcoin

import io.circe.*
import io.circe.generic.semiauto.*

case class Utxo(txid: String, vout: Long, status: Status, value: Long)
object Utxo {
  given Encoder[Utxo] = deriveEncoder[Utxo]
  given Decoder[Utxo] = deriveDecoder[Utxo]
}

// Blockstream only sends the block fields once the transaction is confirmed
case class Status(
    confirmed: Boolean,
    blockHeight: Option[Long],
    blockHash: Option[String],
    blockTime: Option[Long]
)
object Status {
  given Encoder[Status] =
    Encoder.forProduct4("confirmed", "block_height", "block_hash", "block_time")(b =>
      (b.confirmed, b.blockHeight, b.blockHash, b.blockTime)
    )
  given Decoder[Status] =
    Decoder.forProduct4("confirmed", "block_height", "block_hash", "block_time")(Status.apply)
}
