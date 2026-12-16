package domain

import (
	"testing"
)

func TestCleanGTIN(t *testing.T) {
	for in, want := range map[string]string{
		"7891000100103":  "07891000100103", // valid EAN-13
		"7891000100104":  "",               // wrong check digit
		"96385074":       "00000096385074", // valid EAN-8
		"2000123000005":  "",               // in-store code
		"0000000000000":  "",
		"78910001001x3":  "",
		" 7891000100103": "07891000100103",
	} {
		if got := CleanGTIN(in); got != want {
			t.Errorf("%q: %q, want %q", in, got, want)
		}
	}
}

func TestPriceAverageAndPrivacy(t *testing.T) {
	// One other house: its price would show through, so only the house's own counts.
	s := PriceStat{OwnSum: 10, OwnN: 2, OtherSum: 30, OtherN: 3, OtherHouses: 1}
	if avg, n, ok := s.Average(); !ok || avg != 5 || n != 2 {
		t.Fatalf("own only: %v %v %v", avg, n, ok)
	}
	s.OtherHouses = 2
	if avg, n, _ := s.Average(); avg != 8 || n != 5 {
		t.Fatalf("pooled: %v %v", avg, n)
	}
	if _, _, ok := (PriceStat{OtherSum: 9, OtherN: 1, OtherHouses: 1}).Average(); ok {
		t.Fatal("one other house alone is hidden")
	}
}

func TestRecommend(t *testing.T) {
	a, b := Market{ID: "a", Name: "Atacado"}, Market{ID: "b", Name: "Bairro"}
	two := 2.0
	half := 0.5
	stat := func(m Market, u Unit, price float64) PriceStat {
		return PriceStat{Market: m, Unit: u, OwnSum: price, OwnN: 1}
	}
	rec := Recommend([]ListLine{
		{ItemID: "milk", PriceKey: "milk", Quantity: &two},
		{ItemID: "tomato", PriceKey: "tomato", Quantity: &half, Unit: "kg"},
		{ItemID: "soap", PriceKey: "soap"},
		{ItemID: "unknown", PriceKey: "nothing"},
	}, map[string][]PriceStat{
		"milk":   {stat(a, "un", 5), stat(b, "un", 6)},
		"tomato": {stat(a, "kg", 8), stat(b, "kg", 6), {Market: b, Unit: "un", OwnSum: 1, OwnN: 1}},
		"soap":   {stat(b, "", 3)},
	})
	if rec.Covered != 3 || rec.Of != 4 || rec.Estimate != 10+3+3 {
		t.Fatalf("estimate: %+v", rec)
	}
	if rec.Items[1].Markets[0].Market.ID != "b" || len(rec.Items[1].Markets) != 2 {
		t.Fatalf("tomato in kg, cheapest at b: %+v", rec.Items[1])
	}
	// Bairro has all three (12 + 3 + 3); Atacado two.
	if rec.Markets[0].Market.ID != "b" || rec.Markets[0].Covered != 3 || rec.Markets[0].Total != 18 {
		t.Fatalf("best market: %+v", rec.Markets)
	}
}

func TestFitsProduct(t *testing.T) {
	if FitsProduct("Leite integral 1 L", "Leite") != 3 || FitsProduct("Leite condensado em pó 395 g", "leite") != 5 {
		t.Fatal("scores")
	}
	if FitsProduct("Leite integral 1 L", "Leite desnatado") != -1 {
		t.Fatal("a missing word doesn't fit")
	}
	if FitsProduct("Ovos brancos 12 un", "Ovo") != 3 {
		t.Fatal("plurals")
	}
}

func TestPackageSizeCost(t *testing.T) {
	two, half := 2.0, 500.0
	p := MarketPrice{Price: 5, Unit: "un"}
	if c := cost(ListLine{Product: "Leite integral 1 L", Quantity: &two, Unit: "l"}, p); c != 10 {
		t.Fatalf("2 l of 1 L bottles: %v", c)
	}
	if c := cost(ListLine{Product: "Café 250 g", Quantity: &half, Unit: "g"}, p); c != 10 {
		t.Fatalf("500 g of 250 g packs: %v", c)
	}
	if c := cost(ListLine{Product: "Café 250 g", Quantity: &two, Unit: "l"}, p); c != 5 {
		t.Fatalf("litres of a weighed pack: %v", c)
	}
	if !UnitFits("Leite integral 1 L", "l") || UnitFits("Leite condensado 395 g", "l") {
		t.Fatal("unit fit")
	}
}
