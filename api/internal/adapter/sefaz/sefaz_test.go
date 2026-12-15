package sefaz

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"testing"

	"github.com/nelsul/easylife/api/internal/domain"
)

const key = "13261212345678000190650010000123451000123456"

func TestText(t *testing.T) {
	page := `<html><head><title>x</title><script>var a = "<b>";</script></head><body>
		<div id="u20" class="txtTopo">SUPERMERCADO CENTRAL LTDA</div><div>CNPJ: 12.345.678/0001-90</div>
		<table><tr><td>LEITE INT 1L</td><td>Qtde.:2</td><td>Vl. Total 9,98</td></tr>
		<tr><td>P&Atilde;O FRANC&Ecirc;S</td><td>Qtde.:0,350</td></tr></table></body></html>`
	got := Text(page)
	for _, want := range []string{"SUPERMERCADO CENTRAL LTDA", "LEITE INT 1L | Qtde.:2 | Vl. Total 9,98", "PÃO FRANCÊS"} {
		if !strings.Contains(got, want) {
			t.Errorf("missing %q in:\n%s", want, got)
		}
	}
	if strings.Contains(got, "var a") || strings.Contains(got, "<") {
		t.Errorf("scripts or tags left:\n%s", got)
	}
}

func TestFetch(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Query().Get("p") == "" {
			http.Error(w, "no", 400)
			return
		}
		w.Write([]byte("<html><body><div>SUPERMERCADO CENTRAL</div><table><tr><td>LEITE INT 1L</td><td>9,98</td></tr></table>" +
			strings.Repeat("<p>linha</p>", 20) + "</body></html>"))
	}))
	defer srv.Close()
	host := strings.Split(strings.TrimPrefix(srv.URL, "http://"), ":")[0]
	f := New()
	f.Sites = map[string]string{host: "AM"}
	f.anyPort = true

	text, gotKey, err := f.Fetch(context.Background(), srv.URL+"/nfceweb/consultarNFCe.jsp?p="+key+"|2|1|1|abcdef")
	if err != nil || gotKey != key || !strings.Contains(text, "LEITE INT 1L") {
		t.Fatalf("fetch: %q %q %v", text, gotKey, err)
	}

	for _, bad := range []string{
		"https://example.test/nfce?p=" + key,             // not a listed site
		srv.URL + "/nfce?p=123",                          // no access key
		"file:///etc/passwd",                             // not http
		"http://sistemas.sefaz.am.gov.br:8080/?p=" + key, // a port: not a real SEFAZ link
	} {
		f := New()
		if _, _, err := f.Fetch(context.Background(), bad); !errors.Is(err, domain.ErrNFCeState) {
			t.Errorf("%s: %v", bad, err)
		}
	}

	down := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { http.Error(w, "down", 503) }))
	defer down.Close()
	u, _ := url.Parse(down.URL)
	f.Sites = map[string]string{u.Hostname(): "SP"}
	if _, _, err := f.Fetch(context.Background(), down.URL+"/?p="+key); !errors.Is(err, domain.ErrNFCeUnavailable) {
		t.Fatalf("site down: %v", err)
	}
}
