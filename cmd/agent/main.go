package main

import (
	"crypto/subtle"
	"encoding/json"
	"errors"
	"fmt"
	"log"
	"net/http"
	"os"
	"runtime"
	"strings"
	"time"

	"servermonitor/internal/metrics"
)

const version = "0.1.0"

func main() {
	if runtime.GOOS != "linux" {
		log.Fatal("the initial server monitor agent supports Linux only")
	}
	token := os.Getenv("SERVERMONITOR_TOKEN")
	if len(token) < 24 {
		log.Fatal("set SERVERMONITOR_TOKEN to a random value of at least 24 characters")
	}
	listen := os.Getenv("SERVERMONITOR_LISTEN")
	if listen == "" {
		listen = "127.0.0.1:8765"
	}

	mux := http.NewServeMux()
	mux.HandleFunc("GET /api/v1/health", authorize(token, func(w http.ResponseWriter, _ *http.Request) {
		writeJSON(w, http.StatusOK, map[string]string{"status": "ok", "version": version})
	}))
	mux.HandleFunc("GET /api/v1/metrics", authorize(token, func(w http.ResponseWriter, _ *http.Request) {
		snapshot, err := metrics.Collect()
		if err != nil {
			http.Error(w, "metrics unavailable", http.StatusServiceUnavailable)
			log.Printf("collect metrics: %v", err)
			return
		}
		writeJSON(w, http.StatusOK, snapshot)
	}))
	mux.HandleFunc("/", func(w http.ResponseWriter, _ *http.Request) {
		http.NotFound(w, nil)
	})

	server := &http.Server{
		Addr:              listen,
		Handler:           securityHeaders(mux),
		ReadHeaderTimeout: 5 * time.Second,
		IdleTimeout:       30 * time.Second,
	}
	log.Printf("server monitor agent %s listening on %s", version, listen)
	log.Fatal(server.ListenAndServe())
}

func authorize(token string, next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		provided := strings.TrimPrefix(r.Header.Get("Authorization"), "Bearer ")
		if subtle.ConstantTimeCompare([]byte(provided), []byte(token)) != 1 {
			w.Header().Set("WWW-Authenticate", "Bearer")
			http.Error(w, "unauthorized", http.StatusUnauthorized)
			return
		}
		next(w, r)
	}
}

func securityHeaders(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		w.Header().Set("Cache-Control", "no-store")
		w.Header().Set("X-Content-Type-Options", "nosniff")
		next.ServeHTTP(w, r)
	})
}

func writeJSON(w http.ResponseWriter, status int, value any) {
	w.WriteHeader(status)
	if err := json.NewEncoder(w).Encode(value); err != nil && !errors.Is(err, os.ErrClosed) {
		log.Printf("write response: %v", fmt.Errorf("encode json: %w", err))
	}
}
