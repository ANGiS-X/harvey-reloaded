#!/usr/bin/env bash
# Runs a branch of Harvey with the staging bot on the testnet, see README.md
set -euo pipefail
shopt -s inherit_errexit nullglob

usage() {
	cat <<-EOF
	Usage: deploy/staging.sh [--fresh-db] [--no-start] BRANCH
	       deploy/staging.sh rm BRANCH

	Creates or updates a worktree with the last commit of the branch, builds and starts it.
	Uses config.staging.properties and a copy of db/ from the main folder. Ctrl+C stops it.

	  --fresh-db   replace the database of the worktree with a new copy of db/
	  --no-start   only prepare and build it
	  rm           remove the worktree with its database
	EOF
}

say() { echo "==> $*"; }
die() { echo "ERROR: $*" >&2; exit 1; }

# setting FILE KEY prints the value like Java reads it: the last one counts
setting() {
	local key=${2//./\\.}
	sed -nE "s/^[[:space:]]*${key}[[:space:]]*[=:][[:space:]]*//p" "$1" | tr -d '\r' | sed -E 's/[[:space:]]+$//' | tail -n 1
}

check_config() {
	local key value node prefix nodes
	[[ -f $CONFIG ]] || die "$CONFIG is missing"
	[[ $(setting "$CONFIG" SIGNUM.testnet) == true ]] || die "SIGNUM.testnet must be true in $CONFIG"
	value=$(setting "$CONFIG" dbpath)
	[[ -z $value || $value == db ]] || die "remove dbpath from $CONFIG, staging must only use its own copy"
	[[ -n $(setting "$CONFIG" token) ]] || die "token is not set in $CONFIG"

	if [[ -f $MAIN/config.properties ]]; then
		for key in token t.token; do
			value=$(setting "$CONFIG" "$key")
			[[ -z $value || $value != "$(setting "$MAIN/config.properties" "$key")" ]] \
				|| die "$key is the same as in config.properties, staging needs its own bot"
		done
		for key in SIGNUM.passphrase SIGNUM_TESTNET.passphrase; do
			value=$(setting "$CONFIG" "$key")
			[[ -z $value || $value != "$(setting "$MAIN/config.properties" "$key")" ]] \
				|| say "WARNING: $key is the same as in config.properties, better use one only for tests"
		done
	fi

	# with a mainnet node it would be real money, whatever SIGNUM.testnet says
	IFS=';' read -ra nodes <<<"$(setting "$CONFIG" SIGNUM.node);$(setting "$CONFIG" SIGNUM_TESTNET.node)"
	for node in "${nodes[@]}"; do
		node=${node//[[:space:]]/}
		[[ -n $node ]] || continue
		prefix=$(curl -fsS --max-time 15 "${node%/}/api?requestType=getConstants" \
			| sed -nE 's/.*"addressPrefix" *: *"([^"]*)".*/\1/p') || die "cannot reach the node $node"
		[[ $prefix == TS ]] || die "$node is not a testnet node"
	done
}

copy_database() {
	local files=("$MAIN"/db/*.h2.db)
	if [[ -d $TREE/db && $FRESH_DB == false ]]; then
		say "keeping the database of the worktree, --fresh-db replaces it"
		return
	fi
	(( ${#files[@]} )) || die "there is no database in $MAIN/db"
	[[ ! -e $MAIN/db/db.lock.db ]] \
		|| die "$MAIN/db is in use, stop that Harvey first. After a crash, delete $MAIN/db/db.lock.db"
	say "copying the database"
	rm -rf "$TREE/db" "$TREE/db.tmp"
	mkdir -m 700 "$TREE/db.tmp"
	cp "${files[@]}" "$TREE/db.tmp/"
	mv "$TREE/db.tmp" "$TREE/db"
}

update_worktree() {
	local commit
	git -C "$MAIN" fetch --quiet origin || say "WARNING: cannot fetch, using what is here"
	if git -C "$MAIN" show-ref --verify --quiet "refs/heads/$BRANCH"; then
		commit=$(git -C "$MAIN" rev-parse "refs/heads/$BRANCH")
		if git -C "$MAIN" show-ref --verify --quiet "refs/remotes/origin/$BRANCH" \
				&& [[ $commit != "$(git -C "$MAIN" rev-parse "refs/remotes/origin/$BRANCH")" ]]; then
			say "WARNING: your local $BRANCH is not the same as on GitHub, using the local one"
		fi
	else
		commit=$(git -C "$MAIN" rev-parse --verify --quiet "refs/remotes/origin/$BRANCH") || die "there is no branch $BRANCH"
	fi

	if [[ -e $TREE ]]; then
		[[ -z $(git -C "$TREE" status --porcelain) ]] || die "there are changes in $TREE, commit or remove them first"
		git -C "$TREE" checkout --quiet --detach "$commit"
	else
		git -C "$MAIN" worktree prune
		git -C "$MAIN" worktree add --quiet --detach "$TREE" "$commit"
	fi
	say "$BRANCH is at $(git -C "$TREE" log -1 --format='%h %s')"
}

FRESH_DB=false START=true REMOVE=false BRANCH=
if [[ ${1:-} == rm ]]; then
	REMOVE=true
	shift
fi
while (( $# )); do
	case $1 in
		--fresh-db) FRESH_DB=true ;;
		--no-start) START=false ;;
		-h|--help) usage; exit ;;
		-*) usage >&2; exit 1 ;;
		*) [[ -z $BRANCH ]] || { usage >&2; exit 1; }; BRANCH=$1 ;;
	esac
	shift
done
[[ -n $BRANCH ]] || { usage >&2; exit 1; }
git check-ref-format --branch "$BRANCH" >/dev/null 2>&1 || die "$BRANCH is not the name of a branch"

# the folder of the repository, also if this runs in a worktree
SELF=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
MAIN=$(dirname "$(git -C "$SELF" rev-parse --path-format=absolute --git-common-dir)")
STAGING=${HARVEY_STAGING:-$MAIN-staging}
CONFIG=$MAIN/config.staging.properties
TREE=$STAGING/${BRANCH//\//-}

# held until Harvey stops, because all worktrees share one bot
mkdir -p "$STAGING"
exec 9>"$STAGING/.lock"
flock -n 9 || die "staging is already running, stop it first"

if [[ $REMOVE == true ]]; then
	[[ -e $TREE ]] || die "there is no $TREE"
	git -C "$MAIN" worktree remove "$TREE"
	say "removed $TREE"
	exit
fi

check_config
update_worktree
install -m 600 "$CONFIG" "$TREE/config.properties"
copy_database

cd "$TREE"
say "building"
# without the lock, the Gradle daemon would keep it
./gradlew --quiet --console=plain shadowJar 9>&-
if [[ $START == true ]]; then
	say "starting in $TREE, Ctrl+C stops it"
	exec java -jar build/libs/harvey.jar
fi
say "ready in $TREE"
