// Package sefaz fetches NFC-e receipts from the states' SEFAZ sites (usecase.NFCeFetcher). The QR
// code on a receipt is a link to the state's site with the receipt's access key; the page shows
// the receipt. Only the sites listed in Sites are fetched, so the API never follows other links.
package sefaz

import (
	"context"
	"errors"
	"fmt"
	"html"
	"io"
	"net/http"
	"net/url"
	"regexp"
	"strings"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
)

// Sites are the SEFAZ hosts whose NFC-e pages are read, by state. Add a state with its host
// once a real receipt from it has been tried.
var Sites = map[string]string{
	"sistemas.sefaz.am.gov.br":   "AM",
	"www.nfce.fazenda.sp.gov.br": "SP",
	"www.fazenda.pr.gov.br":      "PR",
}

// Fetcher reads NFC-e pages.
type Fetcher struct {
	HTTP  *http.Client
	Sites map[string]string
	// anyPort lets tests reach a local server; real SEFAZ links have no port.
	anyPort bool
}

func New() *Fetcher {
	f := &Fetcher{Sites: Sites}
	f.HTTP = &http.Client{
		Timeout: 20 * time.Second,
		// Redirects stay on the listed sites.
		CheckRedirect: func(req *http.Request, via []*http.Request) error {
			if len(via) >= 5 || !f.allowed(req.URL) {
				return errors.New("sefaz: redirect off the listed sites")
			}
			return nil
		},
	}
	return f
}

func (f *Fetcher) allowed(u *url.URL) bool {
	_, ok := f.Sites[strings.ToLower(u.Hostname())]
	return ok && (u.Scheme == "http" || u.Scheme == "https") && (u.Port() == "" || f.anyPort)
}

var keyRe = regexp.MustCompile(`[0-9]{44}`)

// pageMax is the most of a page read: NFC-e pages are tens of KB.
const pageMax = 2 << 20

func (f *Fetcher) Fetch(ctx context.Context, qrURL string) (string, string, error) {
	u, err := url.Parse(strings.TrimSpace(qrURL))
	if err != nil || !f.allowed(u) {
		return "", "", domain.ErrNFCeState
	}
	// The access key leads the "p" parameter: p=<key>|<version>|<environment>|...
	key := keyRe.FindString(u.Query().Get("p"))
	if key == "" {
		key = keyRe.FindString(u.Query().Get("chNFe"))
	}
	if key == "" {
		return "", "", domain.ErrNFCeState
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, u.String(), nil)
	if err != nil {
		return "", "", domain.ErrNFCeState
	}
	req.Header.Set("User-Agent", "Mozilla/5.0 (compatible; EasyLife; +https://easylife.nelsul.com)")
	req.Header.Set("Accept", "text/html")
	res, err := f.HTTP.Do(req)
	if err != nil {
		return "", "", fmt.Errorf("%w: %v", domain.ErrNFCeUnavailable, err)
	}
	defer res.Body.Close()
	if res.StatusCode != http.StatusOK {
		return "", "", fmt.Errorf("%w: %s answered %d", domain.ErrNFCeUnavailable, u.Hostname(), res.StatusCode)
	}
	raw, err := io.ReadAll(io.LimitReader(res.Body, pageMax))
	if err != nil {
		return "", "", fmt.Errorf("%w: %v", domain.ErrNFCeUnavailable, err)
	}
	text := Text(string(raw))
	if len(text) < 80 {
		return "", "", fmt.Errorf("%w: %s sent an empty page", domain.ErrNFCeUnavailable, u.Hostname())
	}
	return text, key, nil
}

var (
	dropRe  = regexp.MustCompile(`(?is)<(script|style|head|noscript)[^>]*>.*?</(script|style|head|noscript)>`)
	breakRe = regexp.MustCompile(`(?i)<(br|/p|/div|/tr|/li|/h[1-6]|/table)[^>]*>`)
	cellRe  = regexp.MustCompile(`(?i)</t[dh]>`)
	tagRe   = regexp.MustCompile(`<[^>]+>`)
	spaceRe = regexp.MustCompile(`[ \t\r\f\v]+`)
	linesRe = regexp.MustCompile(`\n\s*\n+`)
)

// textMax is the most text sent on: a receipt with hundreds of lines fits.
const textMax = 60_000

// Text turns a page into its readable text: rows on their own lines, cells apart.
func Text(page string) string {
	s := dropRe.ReplaceAllString(page, " ")
	s = breakRe.ReplaceAllString(s, "\n")
	s = cellRe.ReplaceAllString(s, " | ")
	s = tagRe.ReplaceAllString(s, " ")
	s = html.UnescapeString(s)
	s = spaceRe.ReplaceAllString(s, " ")
	s = linesRe.ReplaceAllString(s, "\n")
	s = strings.TrimSpace(s)
	if len(s) > textMax {
		s = s[:textMax]
	}
	return s
}
