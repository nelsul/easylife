package httpapi

import (
	"html/template"
	"net/http"
	"regexp"

	"github.com/go-chi/chi/v5"
)

// The page a house's link opens (https://easylife.nelsul.com/join/<code>). It shows nothing
// about the house: it hands the code to the app (easylife://join/<code>), which shows the house
// to the signed-in person and sends the request to join.

var codeRe = regexp.MustCompile(`^[a-z0-9]{6,32}$`)

type joinPageText struct {
	Lang, Title, Body, Open, NoApp string
}

var joinPageTexts = map[bool]joinPageText{
	false: {"pt-BR", "Entrar numa casa no EasyLife", "Você recebeu um link para entrar numa casa. Abra no app EasyLife para pedir para entrar: o dono da casa aprova.", "Abrir no EasyLife", "Ainda não tem o app? Peça a quem mandou o link."},
	true:  {"en", "Join a house on EasyLife", "You got a link to join a house. Open it in the EasyLife app to ask to join: the house's owner approves.", "Open in EasyLife", "Don't have the app yet? Ask whoever sent you the link."},
}

var joinPage = template.Must(template.New("join").Parse(`<!doctype html>
<html lang="{{.Lang}}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title>{{.Title}}</title>
<style>
:root{color-scheme:light dark;--bg:#F4F7F5;--card:#FFFFFF;--text:#17211C;--muted:#5B6B63;--accent:#2F7A57;--on:#FFFFFF}
@media (prefers-color-scheme:dark){:root{--bg:#0F1513;--card:#18211D;--text:#E8F0EC;--muted:#9AAEA4;--accent:#8FD4B2;--on:#0F1513}}
body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:var(--bg);color:var(--text);font:17px/1.5 -apple-system,system-ui,sans-serif}
main{max-width:360px;margin:24px;padding:28px;border-radius:24px;background:var(--card)}
h1{margin:16px 0 8px;font-size:24px;line-height:1.2}
p{margin:0 0 20px;color:var(--muted)}
a.button{display:block;padding:14px;border-radius:16px;background:var(--accent);color:var(--on);text-align:center;font-weight:600;text-decoration:none}
small{display:block;margin-top:16px;color:var(--muted);font-size:14px}
</style>
</head>
<body>
<main>
<svg width="56" height="56" viewBox="0 0 100 100" aria-hidden="true"><rect width="100" height="100" rx="22.5" fill="#CFEBDD"/><path d="M37 42v-5a13 13 0 0 1 26 0v5" fill="none" stroke="#2B5F8C" stroke-width="6" stroke-linecap="round"/><path d="M21 42h58l-4 37a6 6 0 0 1-6 5H31a6 6 0 0 1-6-5z" fill="#2B5F8C"/><path d="M38 62l8 8 16-17" fill="none" stroke="#FFFFFF" stroke-width="6.5" stroke-linecap="round" stroke-linejoin="round"/><path d="M56 40c-1-13 9-23 24-23 0 14-10 23-24 23z" fill="#2F7A57"/></svg>
<h1>{{.Title}}</h1>
<p>{{.Body}}</p>
<a class="button" href="{{.AppURL}}">{{.Open}}</a>
<small>{{.NoApp}}</small>
</main>
</body>
</html>
`))

func (s *Server) handleJoinPage(w http.ResponseWriter, r *http.Request) {
	code := chi.URLParam(r, "code")
	if !codeRe.MatchString(code) {
		http.NotFound(w, r)
		return
	}
	text := joinPageTexts[english(r)]
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.Header().Set("Referrer-Policy", "no-referrer")
	_ = joinPage.Execute(w, struct {
		joinPageText
		AppURL template.URL
	}{text, template.URL("easylife://join/" + code)})
}
