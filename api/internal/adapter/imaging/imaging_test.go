package imaging

import (
	"bytes"
	"image"
	"image/color"
	"image/jpeg"
	"testing"
	"time"

	_ "golang.org/x/image/webp"
)

func photo(w, h int) []byte {
	img := image.NewRGBA(image.Rect(0, 0, w, h))
	for y := 0; y < h; y++ {
		for x := 0; x < w; x++ {
			img.Set(x, y, color.RGBA{uint8(x * 255 / w), uint8(y * 255 / h), uint8((x + y) % 256), 255})
		}
	}
	var buf bytes.Buffer
	_ = jpeg.Encode(&buf, img, &jpeg.Options{Quality: 75})
	return buf.Bytes()
}

func TestFit(t *testing.T) {
	src := photo(1600, 1200)
	start := time.Now()
	pics, err := New().Fit(src, 1600, 400)
	if err != nil {
		t.Fatal(err)
	}
	t.Logf("jpeg %d KB → webp %d KB + thumb %d KB in %v", len(src)/1024, len(pics[0].Data)/1024, len(pics[1].Data)/1024, time.Since(start))
	for i, want := range [][2]int{{1600, 1200}, {400, 300}} {
		p := pics[i]
		img, format, err := image.Decode(bytes.NewReader(p.Data))
		if err != nil || format != "webp" || p.ContentType != "image/webp" {
			t.Fatalf("%d: %v %s", i, err, format)
		}
		if b := img.Bounds(); b.Dx() != want[0] || b.Dy() != want[1] || p.Width != want[0] || p.Height != want[1] {
			t.Fatalf("%d: %v", i, b)
		}
	}
	// A small photo isn't enlarged; a tall one fits by its height.
	pics, _ = New().Fit(photo(300, 900), 400)
	if pics[0].Width != 133 || pics[0].Height != 400 {
		t.Fatalf("tall: %+v", pics[0])
	}
	pics, _ = New().Fit(photo(200, 100), 400)
	if pics[0].Width != 200 {
		t.Fatalf("not enlarged: %+v", pics[0])
	}
	if _, err := New().Fit([]byte{0xFF, 0xD8, 0xFF, 1, 2, 3}); err == nil {
		t.Fatal("not a photo")
	}
}
