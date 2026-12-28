#!/usr/bin/env bash
# Installs and updates Harvey as a systemd service, see README.md
set -euo pipefail
shopt -s inherit_errexit

REPO=ohager/harvey-reloaded
API=${HARVEY_API:-https://api.github.com}
APP=/opt/harvey
STATE=/var/lib/harvey
ETC=/etc/harvey
BACKUPS=/var/backups/harvey
TOKEN_FILE=$ETC/github-token
UNIT=/etc/systemd/system/harvey.service
KEEP_BACKUPS=10
START_TIMEOUT=180

usage() {
	cat <<-EOF
	Usage: sudo harvey COMMAND

	  install [VERSION]   install Harvey, or repair the installation
	  update [VERSION]    update to the latest or the given version, goes back if it does not start
	  rollback            go back to the version before the last update
	  backup              back up the database, stops Harvey for a moment
	  start|stop|restart  control the service
	  status              show the version and the state
	  logs                follow the log
	EOF
}

say() { echo "==> $*"; }
die() { echo "ERROR: $*" >&2; exit 1; }

# The token is passed as a file, so that it does not show up in the process list
github() {
	if [[ -s $TOKEN_FILE ]]; then
		curl -fsSL --retry 3 -H @<(printf 'Authorization: Bearer %s' "$(<"$TOKEN_FILE")") "$@"
	else
		curl -fsSL --retry 3 "$@"
	fi
}

version_of() { if [[ -L $1 ]]; then basename "$(readlink "$1")"; fi; }

# Downloads a release and prints its version
download() {
	local wanted=${1:-} path=releases/latest release version tmp name id
	[[ -z $wanted ]] || path=releases/tags/$wanted
	release=$(github "$API/repos/$REPO/$path") \
		|| die "cannot read the release ${wanted:-latest}. Does it exist, and is the token in $TOKEN_FILE still valid?"
	version=$(jq -r .tag_name <<<"$release")
	[[ $version =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]] || die "unexpected version $version"

	if [[ ! -d $APP/releases/$version ]]; then
		say "downloading $version" >&2
		mkdir -p "$APP/releases"
		rm -rf "$APP"/releases/.tmp.*
		tmp=$(mktemp -d "$APP/releases/.tmp.XXXXXX")
		for name in harvey.jar harvey.sh harvey.service config-sample.properties SHA256SUMS; do
			id=$(jq -r --arg name "$name" '.assets[] | select(.name == $name) | .id' <<<"$release")
			[[ -n $id ]] || die "$version has no file $name"
			github -H 'Accept: application/octet-stream' -o "$tmp/$name" "$API/repos/$REPO/releases/assets/$id" \
				|| die "cannot download $name"
		done
		(cd "$tmp" && sha256sum --check --strict --quiet SHA256SUMS) >&2 || die "the download is damaged"
		chmod 755 "$tmp"
		chmod 644 "$tmp"/*
		mv "$tmp" "$APP/releases/$version"
	fi
	echo "$version"
}

# Uses a downloaded version from the next start on
activate() {
	local dir=$APP/releases/$1
	ln -sfn "$dir" "$APP/current.new" && mv -T "$APP/current.new" "$APP/current"
	install -m 644 "$dir/harvey.service" "$UNIT"
	# replaces the file instead of writing into this running script
	install -m 755 "$dir/harvey.sh" /usr/local/bin/harvey.new && mv /usr/local/bin/harvey.new /usr/local/bin/harvey
	systemctl daemon-reload
}

is_configured() {
	[[ -f $STATE/config.properties ]] && ! grep -q '^token=your bot token' "$STATE/config.properties"
}

# Starts Harvey and waits until it says that it is running
start_and_check() {
	local id waited=0
	systemctl restart harvey || return 1
	id=$(systemctl show -p InvocationID --value harvey)
	while ((waited < START_TIMEOUT)); do
		sleep 2
		waited=$((waited + 2))
		[[ $(systemctl show -p InvocationID --value harvey) == "$id" ]] || return 1
		systemctl is-active -q harvey || return 1
		# not grep -q, it would stop reading early and break the pipe
		if journalctl -o cat "_SYSTEMD_INVOCATION_ID=$id" | grep 'Harvey .* is running' >/dev/null; then
			return 0
		fi
	done
	return 1
}

# Harvey has to be stopped
save_database() {
	local db file
	db=$(sed -n 's/^dbpath *= *//p' "$STATE/config.properties" 2>/dev/null | tail -1)
	db=${db:-db}
	if [[ ! -e $STATE/$db ]]; then
		say "no database to back up yet"
		return
	fi
	# set -e does not work here, because the callers check the result
	install -d -m 700 "$BACKUPS" || return 1
	file=$BACKUPS/db-$(date +%Y%m%d-%H%M%S)-$(version_of "$APP/current").tgz
	(umask 077 && tar -czf "$file.part" -C "$STATE" "$db" && mv "$file.part" "$file") || return 1
	say "database saved to $file"
	find "$BACKUPS" -name 'db-*.tgz' | sort -r | tail -n +$((KEEP_BACKUPS + 1)) | xargs -r rm --
}

# Changes the version, and goes back if the new one does not start
switch_to() {
	local new=$1 old was_active=no
	old=$(version_of "$APP/current")
	systemctl is-active -q harvey && was_active=yes
	systemctl stop harvey
	if ! save_database; then
		[[ $was_active == no ]] || systemctl start harvey
		die "the backup failed, nothing was changed"
	fi
	ln -sfn "$APP/releases/$old" "$APP/previous"
	activate "$new"
	if [[ $was_active == no ]]; then
		say "$new is installed. Harvey was not running, start it with: sudo harvey start"
		return
	fi
	say "starting $new"
	if start_and_check; then
		say "$new is running"
		return
	fi
	journalctl -u harvey -n 30 --no-pager -o cat >&2 || true
	# The database stays as it is: coins may have been sent in the meantime
	say "$new does not start, going back to $old" >&2
	activate "$old"
	start_and_check || die "$old does not start either, see: sudo harvey logs"
	die "$new does not start, $old is running again"
}

# Finds a Java that is new enough. The one of the system first, so that updates of it are used
find_java() {
	local java major
	for java in ${JAVA_HOME:+"$JAVA_HOME/bin/java"} /usr/bin/java "$(command -v java || true)" \
			/usr/lib/jvm/*/bin/java /usr/local/*/bin/java /opt/*/bin/java /opt/*/*/bin/java; do
		[[ -x $java ]] || continue
		# the service has no access to home folders
		[[ ! $(readlink -f "$java") =~ ^/(home|root)/ ]] || continue
		major=$("$java" -XshowSettings:properties -version 2>&1 | sed -n 's/.*java.specification.version = //p') || continue
		if [[ $major =~ ^(2[1-9]|[3-9][0-9])$ ]]; then
			echo "$java"
			return
		fi
	done
}

install_packages() {
	local missing=() java
	command -v curl >/dev/null || missing+=(curl)
	command -v jq >/dev/null || missing+=(jq)
	java=$(find_java)
	[[ -n $java ]] || missing+=(openjdk-21-jre-headless)
	if ((${#missing[@]})); then
		command -v apt-get >/dev/null || die "please install: ${missing[*]}"
		say "installing ${missing[*]}"
		apt-get update -q
		DEBIAN_FRONTEND=noninteractive apt-get install -y -q --no-install-recommends "${missing[@]}"
		java=$(find_java)
	fi
	[[ -n $java ]] || die "Harvey needs Java 21 or newer. If you have it: sudo JAVA_HOME=/path/to/jdk bash $0 install"
	say "using $java"
	mkdir -p "$APP"
	ln -sfn "$java" "$APP/java"
}

cmd_install() {
	[[ -d /run/systemd/system ]] || die "this server does not use systemd"
	install_packages
	install -d -m 700 "$ETC"
	# only needed while the repository is private
	if [[ ! -s $TOKEN_FILE ]] && ! github -o /dev/null "$API/repos/$REPO" 2>/dev/null && { : </dev/tty; } 2>/dev/null; then
		local token
		read -rsp "GitHub token that can read $REPO (not shown): " token </dev/tty
		echo
		(umask 077 && printf '%s' "$token" >"$TOKEN_FILE")
		if ! github -o /dev/null "$API/repos/$REPO"; then
			rm "$TOKEN_FILE"
			die "GitHub does not accept this token for $REPO, please try again"
		fi
	fi
	id harvey &>/dev/null || useradd --system --home-dir "$STATE" --shell /usr/sbin/nologin harvey
	install -d -m 700 -o harvey -g harvey "$STATE"

	if [[ -L $APP/current && $(systemctl is-active harvey) == active ]]; then
		die "Harvey is already running, use: sudo harvey update"
	fi
	local version
	version=$(download "${1:-}")
	activate "$version"
	[[ -f $STATE/config.properties ]] \
		|| install -m 600 -o harvey -g harvey "$APP/current/config-sample.properties" "$STATE/config.properties"
	systemctl enable -q harvey
	say "$version is installed"
	cat <<-EOF

	Next steps:
	  1. Stop Harvey everywhere else. Two of them with the same wallet would credit deposits twice.
	  2. Fill in the settings:   sudo nano $STATE/config.properties
	  3. Moving from elsewhere?  Copy the folder db to $STATE/db
	  4. Start it:               sudo harvey start
	EOF
}

cmd_start() {
	is_configured || die "please fill in $STATE/config.properties first"
	# files that were copied by root
	chown -R harvey:harvey "$STATE"
	chmod 600 "$STATE/config.properties"
	say "starting $(version_of "$APP/current")"
	start_and_check || { journalctl -u harvey -n 30 --no-pager -o cat >&2; die "Harvey does not start, see above"; }
	say "Harvey is running"
}

cmd_update() {
	local version
	version=$(download "${1:-}")
	if [[ $version == "$(version_of "$APP/current")" ]]; then
		say "$version is already installed"
		return
	fi
	switch_to "$version"
}

cmd_rollback() {
	local version
	version=$(version_of "$APP/previous")
	[[ -n $version && $version != "$(version_of "$APP/current")" ]] || die "there is no version to go back to"
	switch_to "$version"
}

cmd_backup() {
	local was_active=no failed=no
	systemctl is-active -q harvey && was_active=yes
	systemctl stop harvey
	save_database || failed=yes
	[[ $was_active == no ]] || systemctl start harvey
	[[ $failed == no ]] || die "the backup failed"
}

main() {
	local command=${1:-help}
	shift || true
	case $command in
		help|-h|--help) usage; return ;;
		install|update|rollback|backup|start|stop|restart|status|logs) ;;
		*) usage >&2; exit 1 ;;
	esac
	((EUID == 0)) || die "please use sudo"
	[[ $command == install || -L $APP/current ]] || die "Harvey is not installed yet, use: install"
	case $command in
		install|update|rollback|backup|start|restart)
			exec 9>/run/lock/harvey-deploy
			flock -n 9 || die "another harvey command is running"
			;;
	esac
	case $command in
		install) cmd_install "$@" ;;
		update) cmd_update "$@" ;;
		rollback) cmd_rollback ;;
		backup) cmd_backup ;;
		start|restart) cmd_start ;;
		stop) systemctl stop harvey ;;
		status) echo "Version: $(version_of "$APP/current")"; systemctl status harvey --no-pager || true ;;
		logs) journalctl -u harvey -n 100 -f -o cat ;;
	esac
}

main "$@"
exit
