// Command easylife is the EasyLife API. It wires the adapters (Postgres, the account service)
// into the use cases and serves them over HTTP; nothing else happens here.
package main

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"strings"
	"syscall"
	"time"
	_ "time/tzdata" // the expiring notice goes out by Brazil's clock, whatever the server's

	"github.com/nelsul/easylife/api/internal/adapter/accounts"
	"github.com/nelsul/easylife/api/internal/adapter/apns"
	"github.com/nelsul/easylife/api/internal/adapter/gemini"
	"github.com/nelsul/easylife/api/internal/adapter/imaging"
	"github.com/nelsul/easylife/api/internal/adapter/postgres"
	"github.com/nelsul/easylife/api/internal/adapter/s3"
	"github.com/nelsul/easylife/api/internal/adapter/sefaz"
	"github.com/nelsul/easylife/api/internal/domain"
	"github.com/nelsul/easylife/api/internal/httpapi"
	"github.com/nelsul/easylife/api/internal/usecase"
)

type config struct {
	Addr        string
	DatabaseURL string
	// The account service's internal API and the token both sides share.
	AccountsURL   string
	AccountsToken string
	// Where people reach the API, for the links the app shares.
	PublicURL string
	// The bucket for pictures: Cloudflare R2 in production, SeaweedFS locally.
	S3 s3.Config
	// The AI provider (Gemini). Without a key, reading receipts answers "unavailable".
	GeminiKey, GeminiModel string
	// APNs's .p8 key (its PEM text), its id and the team's. Without them, no pushes.
	APNSKey, APNSKeyID, APNSTeamID, APNSTopic string
	// RecipeAdmins are the handles that are always recipe admins.
	RecipeAdmins []string
}

func loadConfig() (config, error) {
	c := config{
		Addr:          os.Getenv("ADDR"),
		DatabaseURL:   os.Getenv("DATABASE_URL"),
		AccountsURL:   os.Getenv("ACCOUNTS_INTERNAL_URL"),
		AccountsToken: os.Getenv("ACCOUNTS_TOKEN"),
		PublicURL:     strings.TrimRight(os.Getenv("PUBLIC_URL"), "/"),
		GeminiKey:     os.Getenv("GEMINI_API_KEY"),
		GeminiModel:   os.Getenv("GEMINI_MODEL"),
		APNSKey:       os.Getenv("APNS_KEY"),
		APNSKeyID:     os.Getenv("APNS_KEY_ID"),
		APNSTeamID:    os.Getenv("APNS_TEAM_ID"),
		APNSTopic:     os.Getenv("APNS_TOPIC"),
	}
	for _, h := range strings.Split(os.Getenv("RECIPE_ADMINS"), ",") {
		if h = strings.TrimPrefix(strings.TrimSpace(h), "@"); h != "" {
			c.RecipeAdmins = append(c.RecipeAdmins, h)
		}
	}
	if c.APNSTopic == "" {
		c.APNSTopic = "com.nelsul.easylife"
	}
	if c.PublicURL == "" {
		c.PublicURL = "https://easylife.nelsul.com"
	}
	c.S3 = s3.Config{
		Endpoint:     os.Getenv("S3_ENDPOINT"),
		AccessKey:    os.Getenv("S3_ACCESS_KEY"),
		SecretKey:    os.Getenv("S3_SECRET_KEY"),
		Bucket:       os.Getenv("S3_BUCKET"),
		UseSSL:       os.Getenv("S3_USE_SSL") != "false",
		Region:       os.Getenv("S3_REGION"),
		CreateBucket: os.Getenv("S3_CREATE_BUCKET") == "true",
	}
	if c.S3.Region == "" {
		c.S3.Region = "auto"
	}
	if c.S3.Endpoint == "" || c.S3.AccessKey == "" || c.S3.SecretKey == "" || c.S3.Bucket == "" {
		return c, errors.New("S3_ENDPOINT, S3_ACCESS_KEY, S3_SECRET_KEY and S3_BUCKET are required")
	}
	if c.Addr == "" {
		c.Addr = ":8080"
	}
	if c.DatabaseURL == "" {
		return c, errors.New("DATABASE_URL is required")
	}
	if c.AccountsURL == "" || c.AccountsToken == "" {
		return c, errors.New("ACCOUNTS_INTERNAL_URL and ACCOUNTS_TOKEN are required")
	}
	return c, nil
}

func main() {
	log := slog.New(slog.NewTextHandler(os.Stdout, nil))
	if err := run(log); err != nil {
		log.Error("fatal", "err", err)
		os.Exit(1)
	}
}

func run(log *slog.Logger) error {
	cfg, err := loadConfig()
	if err != nil {
		return err
	}
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	db, err := postgres.Connect(ctx, cfg.DatabaseURL)
	if err != nil {
		return err
	}
	defer db.Close()
	if err := postgres.Migrate(ctx, db, log); err != nil {
		return fmt.Errorf("migrate: %w", err)
	}

	photos, err := s3.New(ctx, cfg.S3)
	if err != nil {
		return fmt.Errorf("storage: %w", err)
	}
	hub := httpapi.NewHub()
	images := imaging.New()
	var reader usecase.ReceiptReader
	var stockReader usecase.StockPhotoReader
	var cook usecase.RecipeGenerator
	if cfg.GeminiKey != "" {
		ai := gemini.New(cfg.GeminiKey, cfg.GeminiModel, domain.FoodIcons)
		reader, stockReader, cook = ai, ai, ai
	} else {
		log.Warn("GEMINI_API_KEY not set: receipts and stock photos can't be read, nor recipes written")
	}
	var sender usecase.PushSender
	if cfg.APNSKey != "" && cfg.APNSKeyID != "" && cfg.APNSTeamID != "" {
		c, err := apns.New(cfg.APNSKey, cfg.APNSKeyID, cfg.APNSTeamID, cfg.APNSTopic)
		if err != nil {
			return err
		}
		sender = c
	} else {
		log.Warn("APNS_KEY, APNS_KEY_ID or APNS_TEAM_ID not set: no push notifications")
	}
	push := usecase.NewPush(&postgres.Devices{DB: db}, sender, log)
	directory := accounts.New(cfg.AccountsURL, cfg.AccountsToken)
	users := &postgres.Users{DB: db}
	houses := &postgres.Houses{DB: db}
	stock := &postgres.Stock{DB: db}
	receipts := &usecase.Receipts{Houses: houses, Repo: &postgres.Receipts{DB: db}, Stock: stock, Reader: reader,
		NFCe: sefaz.New(), Photos: photos, Events: hub}
	recipes := &usecase.Recipes{Repo: &postgres.Recipes{DB: db}, Houses: houses, Stock: stock, Photos: photos, Images: images, AI: cook,
		ConfigAdmins: cfg.RecipeAdmins, Notify: push}
	status := &usecase.Status{Repo: &postgres.Status{DB: db}, Accounts: directory, Photos: photos, Images: images, Recipes: recipes, Notify: push}
	api := &httpapi.Server{
		Sessions:  &usecase.Sessions{Accounts: directory, Users: users},
		Houses:    &usecase.Houses{Repo: houses},
		Joining:   &usecase.Joining{Houses: houses, Joins: &postgres.Joins{DB: db}, Accounts: directory, Users: users, Notify: push},
		Stock:     &usecase.Stock{Houses: houses, Repo: stock, Events: hub, Photos: photos, Images: images, Reader: stockReader, Notify: push},
		Receipts:  receipts,
		Push:      push,
		Recipes:   recipes,
		Status:    status,
		Prices:    &usecase.Prices{Houses: houses, Stock: stock, Repo: &postgres.Prices{DB: db}},
		Hub:       hub,
		PublicURL: cfg.PublicURL,
		Log:       log,
	}
	go cleanDrafts(ctx, receipts, log)
	go push.Run(ctx)
	go cleanStatus(ctx, status, log)
	go tellExpiring(ctx, api.Stock, log)
	srv := &http.Server{Addr: cfg.Addr, Handler: api.Handler(), ReadHeaderTimeout: 10 * time.Second}
	go func() {
		<-ctx.Done()
		shutdown, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		_ = srv.Shutdown(shutdown)
	}()
	log.Info("listening", "addr", cfg.Addr)
	if err := srv.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
		return err
	}
	return nil
}

// cleanDrafts drops, every hour, the receipt drafts nobody reviewed in a week, with their photos.
func cleanDrafts(ctx context.Context, receipts *usecase.Receipts, log *slog.Logger) {
	tick := time.NewTicker(time.Hour)
	defer tick.Stop()
	for {
		if err := receipts.CleanExpiredDrafts(ctx); err != nil && ctx.Err() == nil {
			log.Error("clean receipt drafts", "err", err)
		}
		select {
		case <-ctx.Done():
			return
		case <-tick.C:
		}
	}
}

// tellExpiring tells each house, once a day from 9:00 in Brazil (São Paulo's clock), about the
// items that started expiring. Each item is told once per date, so a restart doesn't repeat it.
func tellExpiring(ctx context.Context, stock *usecase.Stock, log *slog.Logger) {
	brazil := domain.Brazil
	tick := time.NewTicker(15 * time.Minute)
	defer tick.Stop()
	lastDay := ""
	for {
		now := time.Now().In(brazil)
		if day := now.Format(time.DateOnly); now.Hour() >= 9 && day != lastDay {
			if err := stock.NotifyExpiring(ctx, now); err != nil && ctx.Err() == nil {
				log.Error("expiring notices", "err", err)
			} else {
				lastDay = day
			}
		}
		select {
		case <-ctx.Done():
			return
		case <-tick.C:
		}
	}
}

// cleanStatus deletes for good, every ten minutes, the food status posts past their 24 hours.
func cleanStatus(ctx context.Context, status *usecase.Status, log *slog.Logger) {
	tick := time.NewTicker(10 * time.Minute)
	defer tick.Stop()
	for {
		if err := status.CleanExpired(ctx); err != nil && ctx.Err() == nil {
			log.Error("clean food status", "err", err)
		}
		select {
		case <-ctx.Done():
			return
		case <-tick.C:
		}
	}
}
