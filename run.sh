#!/bin/bash

# Java Unit Test Generator - Run Script

# Colors for output
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m' # No Color

echo -e "${GREEN}Java Unit Test Generator${NC}"
echo "================================"

# Check for ANTHROPIC_API_KEY
if [ -z "$ANTHROPIC_API_KEY" ]; then
    echo -e "${YELLOW}Warning: ANTHROPIC_API_KEY not set${NC}"
    echo "Set it with: export ANTHROPIC_API_KEY='your-key-here'"
    echo ""
fi

# Function to show usage
show_usage() {
    echo "Usage:"
    echo "  ./run.sh server              # Start REST API server"
    echo "  ./run.sh parse <path>        # Parse project"
    echo "  ./run.sh generate <path>     # Generate tests"
    echo ""
    echo "Examples:"
    echo "  ./run.sh server"
    echo "  ./run.sh parse ./example"
    echo "  ./run.sh generate ./example/Calculator.java"
    echo "  ./run.sh generate ./example"
}

# Check if Maven is installed
if ! command -v mvn &> /dev/null; then
    echo -e "${RED}Error: Maven is not installed${NC}"
    echo "Install Maven: https://maven.apache.org/install.html"
    exit 1
fi

# Check arguments
if [ $# -eq 0 ]; then
    show_usage
    exit 0
fi

COMMAND=$1

case $COMMAND in
    server)
        echo -e "${GREEN}Starting REST API server...${NC}"
        mvn spring-boot:run
        ;;
    
    parse)
        if [ -z "$2" ]; then
            echo -e "${RED}Error: Project path required${NC}"
            echo "Usage: ./run.sh parse <project-path>"
            exit 1
        fi
        echo -e "${GREEN}Parsing project: $2${NC}"
        mvn spring-boot:run -Dspring-boot.run.arguments="--cli.mode=true,parse,$2"
        ;;
    
    generate)
        if [ -z "$2" ]; then
            echo -e "${RED}Error: File or project path required${NC}"
            echo "Usage: ./run.sh generate <file-or-project-path>"
            exit 1
        fi
        echo -e "${GREEN}Generating tests for: $2${NC}"
        mvn spring-boot:run -Dspring-boot.run.arguments="--cli.mode=true,generate,$2"
        ;;
    
    build)
        echo -e "${GREEN}Building project...${NC}"
        mvn clean package
        ;;
    
    test)
        echo -e "${GREEN}Running tests...${NC}"
        mvn test
        ;;
    
    *)
        echo -e "${RED}Unknown command: $COMMAND${NC}"
        echo ""
        show_usage
        exit 1
        ;;
esac
