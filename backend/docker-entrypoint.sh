#!/bin/sh
set -e

# Spring Boot expects a JDBC URL of the form
#   jdbc:postgresql://host:port/dbname
# with the credentials in SPRING_DATASOURCE_USERNAME / _PASSWORD.
#
# Two common deployment mistakes are healed here, so a Render service starts
# even when the platform-generated connection string is pasted verbatim:
#
#   1. A malformed SPRING_DATASOURCE_URL that embeds credentials and/or omits
#      the port, e.g. jdbc:postgresql://user:pass@host/db
#      (this is exactly what Render's DATABASE_URL looks like).
#   2. No SPRING_DATASOURCE_URL at all, but a platform-injected DATABASE_URL
#      in libpq form: postgres://user:password@host/dbname

normalise_sping_url() {
  case "$1" in
    *://*@*) ;;
    *) return 1 ;;
  esac
  rest="${1#*://}"
  creds="${rest%%@*}"
  hostpart="${rest#*@}"
  query=""
  case "$hostpart" in
    *\?*) query="?${hostpart#*\?}"; hostpart="${hostpart%%\?*}" ;;
  esac
  db=""
  case "$hostpart" in
    */*) db="${hostpart#*/}"; hostport="${hostpart%%/*}" ;;
    *) hostport="$hostpart" ;;
  esac
  host="${hostport%%:*}"
  port="${hostport#*:}"
  [ "$port" = "$hostport" ] && port=5432
  echo "jdbc:postgresql://${host}:${port}/${db}${query}"
  echo "${creds%%:*}"
  echo "${creds#*:}"
}

if [ -n "${SPRING_DATASOURCE_URL:-}" ]; then
  normalised="$(normalise_sping_url "$SPRING_DATASOURCE_URL" || true)"
  if [ -n "$normalised" ]; then
    url="$(printf '%s\n' "$normalised" | sed -n '1p')"
    user="$(printf '%s\n' "$normalised" | sed -n '2p')"
    pass="$(printf '%s\n' "$normalised" | sed -n '3p')"
    export SPRING_DATASOURCE_URL="$url"
    [ -n "${SPRING_DATASOURCE_USERNAME:-}" ] || export SPRING_DATASOURCE_USERNAME="$user"
    [ -n "${SPRING_DATASOURCE_PASSWORD:-}" ] || export SPRING_DATASOURCE_PASSWORD="$pass"
  fi
fi

if [ -n "${DATABASE_URL:-}" ]; then
  case "${SPRING_DATASOURCE_URL:-}" in
    jdbc:*) ;;  # already a JDBC URL; keep it (and any explicit credentials)
    *)
      rest="${DATABASE_URL#*://}"
      creds="${rest%%@*}"
      hostpart="${rest#*@}"
      db="${hostpart##*/}"
      db="${db%%\?*}"
      hostport="${hostpart%%/*}"
      host="${hostport%%:*}"
      port="${hostport#*:}"
      [ "$port" = "$hostport" ] && port=5432
      export SPRING_DATASOURCE_URL="jdbc:postgresql://${host}:${port}/${db}"
      [ -n "${SPRING_DATASOURCE_USERNAME:-}" ] || export SPRING_DATASOURCE_USERNAME="${creds%%:*}"
      [ -n "${SPRING_DATASOURCE_PASSWORD:-}" ] || export SPRING_DATASOURCE_PASSWORD="${creds#*:}"
      ;;
  esac
fi

exec java -XX:MaxRAMPercentage=75 -Djava.security.egd=file:/dev/./urandom -jar /app/app.jar "$@"
