#!/bin/bash
#
# Setup script for Git hooks
# Run once to install pre-commit hooks
#

echo "🔧 Setting up Git hooks for VINDA..."

# Check if we're in the root directory
if [ ! -d ".git" ]; then
    echo "❌ Error: Must be run from repository root directory"
    exit 1
fi

# Check if pre-commit hook already exists
if [ -f ".git/hooks/pre-commit" ]; then
    echo "⚠️  Pre-commit hook already exists"
    read -p "Overwrite existing hook? (y/n) " -n 1 -r
    echo
    if [[ ! $REPLY =~ ^[Yy]$ ]]; then
        echo "❌ Installation cancelled"
        exit 1
    fi
    
    # Backup existing hook
    mv .git/hooks/pre-commit .git/hooks/pre-commit.backup
    echo "📦 Backed up existing hook to .git/hooks/pre-commit.backup"
fi

# Copy and make executable
if [ -f "backend/scripts/pre-commit" ]; then
    cp backend/scripts/pre-commit .git/hooks/pre-commit
    chmod +x .git/hooks/pre-commit
    echo "✅ Pre-commit hook installed successfully!"
else
    echo "❌ Error: backend/scripts/pre-commit not found"
    exit 1
fi

# Test the hook
echo ""
echo "🧪 Testing hook..."
if .git/hooks/pre-commit; then
    echo "✅ Hook is working correctly!"
else
    echo "⚠️  Hook test failed, but installation completed"
fi

echo ""
echo "📝 Hook installed at: .git/hooks/pre-commit"
echo "💡 The hook will run automatically before each commit"
echo "💡 To bypass: git commit --no-verify"
echo ""
echo "🎉 Setup complete!"

