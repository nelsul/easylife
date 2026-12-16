// Package imaging prepares photos for storage: decoded once, fitted in each size asked (never
// enlarged), and encoded as lossy WebP, which is a third to half the size of the apps' JPEGs.
// Encoding drops every metadata block (EXIF, GPS). It implements usecase.ImageProcessor.
package imaging

import (
	"bytes"
	"fmt"
	"image"
	"image/draw"
	_ "image/jpeg" // the apps send JPEGs
	_ "image/png"

	"github.com/gen2brain/webp"
	xdraw "golang.org/x/image/draw"
	_ "golang.org/x/image/webp"

	"github.com/nelsul/easylife/api/internal/domain"
	"github.com/nelsul/easylife/api/internal/usecase"
)

// MaxPixels refuses images that would take too much memory to decode (about 40 megapixels).
const MaxPixels = 40_000_000

// Processor encodes at Quality (0–100).
type Processor struct{ Quality int }

// New is a processor at quality 78: no visible loss on a phone screen.
func New() *Processor { return &Processor{Quality: 78} }

func (p *Processor) Fit(photo []byte, sides ...int) ([]usecase.Picture, error) {
	cfg, _, err := image.DecodeConfig(bytes.NewReader(photo))
	if err != nil || cfg.Width <= 0 || cfg.Height <= 0 || cfg.Width*cfg.Height > MaxPixels {
		return nil, domain.ErrBadPhoto
	}
	src, _, err := image.Decode(bytes.NewReader(photo))
	if err != nil {
		return nil, domain.ErrBadPhoto
	}
	out := make([]usecase.Picture, 0, len(sides))
	for _, side := range sides {
		img := fit(src, side)
		var buf bytes.Buffer
		if err := webp.Encode(&buf, img, webp.Options{Quality: p.Quality, Method: 4}); err != nil {
			return nil, fmt.Errorf("webp: %w", err)
		}
		b := img.Bounds()
		out = append(out, usecase.Picture{Data: buf.Bytes(), ContentType: "image/webp", Width: b.Dx(), Height: b.Dy()})
	}
	return out, nil
}

// fit scales img so its longest side is at most side pixels.
func fit(img image.Image, side int) image.Image {
	b := img.Bounds()
	w, h := b.Dx(), b.Dy()
	if side <= 0 || (w <= side && h <= side) {
		dst := image.NewRGBA(image.Rect(0, 0, w, h))
		draw.Draw(dst, dst.Bounds(), img, b.Min, draw.Src)
		return dst
	}
	if w >= h {
		h, w = max(1, h*side/w), side
	} else {
		w, h = max(1, w*side/h), side
	}
	dst := image.NewRGBA(image.Rect(0, 0, w, h))
	xdraw.CatmullRom.Scale(dst, dst.Bounds(), img, b, draw.Src, nil)
	return dst
}
