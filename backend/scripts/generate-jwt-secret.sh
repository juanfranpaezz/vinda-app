#!/bin/bash

# Script to generate a strong JWT secret key for VINDA
# Usage: ./generate-jwt-secret.sh

echo "Generating JWT secret key..."
SECRET=$(openssl rand -base64 32)

echo ""
echo "=========================================="
echo "JWT Secret Key Generated:"
echo "=========================================="
echo "$SECRET"
echo "=========================================="
echo ""
echo "Add this to your environment variables:"
echo "  export JWT_SECRET=\"$SECRET\""
echo ""
echo "Or add to your .env file:"
echo "  JWT_SECRET=$SECRET"
echo ""
echo "IMPORTANT: Keep this secret secure and never commit it to version control!"

