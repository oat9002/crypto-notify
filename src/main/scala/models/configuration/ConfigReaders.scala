package models.configuration

import com.typesafe.config.{Config, ConfigException}

// An environment variable set to "" still overrides the setting, so blank counts as missing:
// a required setting fails, and an optional section stays off.
extension (config: Config)
  def nonBlankString(key: String): String = {
    val value = config.getString(key)
    if (value.trim.isEmpty) throw ConfigException.BadValue(key, "must not be blank")
    value
  }
