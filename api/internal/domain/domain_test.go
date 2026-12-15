package domain

import (
	"strings"
	"testing"
)

func TestCleanHouseName(t *testing.T) {
	for _, tc := range []struct {
		in, want string
		err      error
	}{
		{"  Apartment  ", "Apartment", nil},
		{"Beach   house\tdowntown", "Beach house downtown", nil},
		{"", "", ErrHouseName},
		{"   ", "", ErrHouseName},
		{strings.Repeat("á", HouseNameMax), strings.Repeat("á", HouseNameMax), nil},
		{strings.Repeat("a", HouseNameMax+1), "", ErrHouseName},
	} {
		got, err := CleanHouseName(tc.in)
		if got != tc.want || err != tc.err {
			t.Errorf("CleanHouseName(%q) = %q, %v; want %q, %v", tc.in, got, err, tc.want, tc.err)
		}
	}
}
