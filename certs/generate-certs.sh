#!/usr/bin/env bash
set -euo pipefail
export MSYS_NO_PATHCONV=1

# ============================================================
# mTLS 开发/测试证书生成脚本
# 用法: ./generate-certs.sh [输出目录] [有效期天数]
# ============================================================

DIR="${1:-certs}"
DAYS="${2:-365}"
EXT_FILE="$DIR/server.ext"
REQ_CONF="$DIR/openssl-minimal.cnf"

echo "==> Output: $DIR, Validity: ${DAYS} days"
mkdir -p "$DIR"

cat > "$REQ_CONF" <<EOF
[ req ]
distinguished_name = dn
prompt = no
[ dn ]
CN = placeholder
EOF
export OPENSSL_CONF="$REQ_CONF"

echo "==> Generating CA..."
openssl ecparam -genkey -name prime256v1 -noout -out "$DIR/ca.key"
openssl req -new -x509 -key "$DIR/ca.key" -sha256 -days "$DAYS" \
  -subj "/CN=Dev CA" -out "$DIR/ca.crt"

echo "==> Generating Server certificate (SAN: localhost, 127.0.0.1)..."
openssl ecparam -genkey -name prime256v1 -noout -out "$DIR/server.key.tmp"
openssl pkcs8 -topk8 -nocrypt -in "$DIR/server.key.tmp" -out "$DIR/server.key"
cat > "$EXT_FILE" <<EOF
subjectAltName=DNS:localhost,IP:127.0.0.1
keyUsage=digitalSignature,keyEncipherment
extendedKeyUsage=serverAuth
EOF
openssl req -new -key "$DIR/server.key" -subj "/CN=localhost" -out "$DIR/server.csr"
openssl x509 -req -in "$DIR/server.csr" -CA "$DIR/ca.crt" -CAkey "$DIR/ca.key" \
  -CAcreateserial -days "$DAYS" -sha256 -extfile "$EXT_FILE" -out "$DIR/server.crt"

echo "==> Generating Client certificate..."
openssl ecparam -genkey -name prime256v1 -noout -out "$DIR/client.key.tmp"
openssl pkcs8 -topk8 -nocrypt -in "$DIR/client.key.tmp" -out "$DIR/client.key"
openssl req -new -key "$DIR/client.key" -subj "/CN=dev-client" -out "$DIR/client.csr"
openssl x509 -req -in "$DIR/client.csr" -CA "$DIR/ca.crt" -CAkey "$DIR/ca.key" \
  -CAcreateserial -days "$DAYS" -sha256 -out "$DIR/client.crt"

rm -f "$DIR"/*.csr "$DIR"/*.srl "$DIR"/*.tmp "$EXT_FILE" "$REQ_CONF"
echo "==> Done. Files in $DIR:"
ls -la "$DIR"/*.crt "$DIR"/*.key
