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

	"github.com/nelsul/easylife/api/internal/adapter/accounts"
	"github.com/nelsul/easylife/api/internal/adapter/postgres"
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
}

func loadConfig() (config, error) {
	c := config{
		Addr:          os.Getenv("ADDR"),
		DatabaseURL:   os.Getenv("DATABASE_URL"),
		AccountsURL:   os.Getenv("ACCOUNTS_INTERNAL_URL"),
		AccountsToken: os.Getenv("ACCOUNTS_TOKEN"),
		PublicURL:     strings.TrimRight(os.Getenv("PUBLIC_URL"), "/"),
	}
	if c.PublicURL == "" {
		c.PublicURL = "https://easylife.nelsul.com"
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

	directory := accounts.New(cfg.AccountsURL, cfg.AccountsToken)
	users := &postgres.Users{DB: db}
	houses := &postgres.Houses{DB: db}
	api := &httpapi.Server{
		Sessions:  &usecase.Sessions{Accounts: directory, Users: users},
		Houses:    &usecase.Houses{Repo: houses},
		Joining:   &usecase.Joining{Houses: houses, Joins: &postgres.Joins{DB: db}, Accounts: directory, Users: users},
		PublicURL: cfg.PublicURL,
		Log:       log,
	}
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
