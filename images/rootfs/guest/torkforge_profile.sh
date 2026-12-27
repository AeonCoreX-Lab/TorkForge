# TorkForge guest shell profile. Adapted in spirit from StrykerOSS
# images/rootfs/guest/stryker_profile.sh (GPL-3.0, see ATTRIBUTION.md);
# branding and aliases are for a build guest, not a pentest shell.
case "$-" in
    *i*) ;;
    *) return 0 2>/dev/null || exit 0 ;;
esac

export TORKFORGE_HOME=${TORKFORGE_HOME:-$HOME/torkforge}
export TORKFORGE_PROJECTS=${TORKFORGE_PROJECTS:-$HOME/projects}
[ -f "$TORKFORGE_HOME/env.sh" ] && . "$TORKFORGE_HOME/env.sh"
[ -z "$TERM" ] && export TERM=xterm-256color

PS1='\[\033[1;38;5;39m\]torkforge\[\033[0m\] \[\033[38;5;75m\]\w\[\033[0m\] \$ '
export PS1

alias ll='ls -lh'
alias la='ls -lha'
alias ..='cd ..'
alias grep='grep --color=auto'
alias doctor='torkforge-doctor.sh'
alias forge-build='torkforge-build.sh'

if [ -z "$__TORKFORGE_GREETED" ]; then
    __TORKFORGE_GREETED=1
    printf '\033[1;38;5;39mTorkForge\033[0m - TorkEngine build guest\n'
    printf 'projects: %s   output: %s/out\n' "$TORKFORGE_PROJECTS" "$TORKFORGE_HOME"
fi
