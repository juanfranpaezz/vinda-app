#!/bin/bash
# Quick deployment verification for vinda.app
echo "=== VINDA Deploy Verification ==="
echo ""

# Check landing page loads
echo "1. Landing page..."
STATUS=$(curl -s -o /dev/null -w "%{http_code}" https://vinda.app)
if [ "$STATUS" = "200" ]; then echo "   PASS (HTTP $STATUS)"; else echo "   FAIL (HTTP $STATUS)"; fi

# Check API health
echo "2. API health..."
HEALTH=$(curl -s https://vinda.app/api/actuator/health | grep -o '"status":"[^"]*"')
if echo "$HEALTH" | grep -q "UP"; then echo "   PASS ($HEALTH)"; else echo "   FAIL ($HEALTH)"; fi

# Check privacy page
echo "3. Privacy page..."
STATUS=$(curl -s -o /dev/null -w "%{http_code}" https://vinda.app/privacy)
if [ "$STATUS" = "200" ]; then echo "   PASS (HTTP $STATUS)"; else echo "   FAIL (HTTP $STATUS)"; fi

# Check terms page
echo "4. Terms page..."
STATUS=$(curl -s -o /dev/null -w "%{http_code}" https://vinda.app/terms)
if [ "$STATUS" = "200" ]; then echo "   PASS (HTTP $STATUS)"; else echo "   FAIL (HTTP $STATUS)"; fi

# Check AI chat endpoint (should return 405 for GET, meaning it exists)
echo "5. AI chat endpoint..."
STATUS=$(curl -s -o /dev/null -w "%{http_code}" https://vinda.app/api/ai/chat)
echo "   HTTP $STATUS (expected 405 or 401)"

echo ""
echo "=== Done ==="
