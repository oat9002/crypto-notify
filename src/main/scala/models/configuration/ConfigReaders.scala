package models.configuration

import com.typesafe.config.{Config, ConfigException}

extension (config: Config)
  def nonBlankString(key: String): String = {
    val value = config.getString(key)
    if (value.trim.isEmpty) throw ConfigException.BadValue(key, "must not be blank")
    value
  }
