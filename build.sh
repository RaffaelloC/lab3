#!/bin/bash

set -e  # stop on error

# Paths
GSON_JAR=gson/gson-2.13.1.jar

# Clean previous build output
rm -rf build temp_gson lib
mkdir -p build/user_utils build/order_book build/server_run build/server_main build/client_main
mkdir lib

echo "Compiling user_utils..."

javac -cp "$GSON_JAR" -d build/user_utils user_utils/*.java

echo "Creating user_utils.jar..."

jar cf lib/user_utils.jar -C build/user_utils user_utils

echo "Compiling order_book..."

javac -cp "$GSON_JAR:lib/user_utils.jar" -d build/order_book order_book/*.java

echo "Creating order_book.jar..."

jar cf lib/order_book.jar -C build/order_book order_book

echo "Compiling server_run..."

javac -cp "$GSON_JAR:lib/user_utils.jar:lib/order_book.jar" -d build/server_run server_run/*.java

echo "Creating server_run.jar..."

jar cf lib/server_run.jar -C build/server_run server_run

echo "Compiling server_main..."

javac -cp "$GSON_JAR:lib/user_utils.jar:lib/order_book.jar:lib/server_run.jar" -d build/server_main server_main/*.java

echo "Compiling client_main..."

javac -cp "$GSON_JAR:lib/user_utils.jar" -d build/client_main client_main/*.java

echo "Extracting gson JAR classes for fat jar..."

mkdir -p temp_gson
cd temp_gson
jar xf ../"$GSON_JAR"  
cd ..

jar cfe server.jar server_main.ServerMain \
    -C build/server_main . \
    -C build/server_run server_run \
    -C build/order_book order_book \
    -C build/user_utils user_utils \
    -C temp_gson .

jar cfe client.jar client_main.ClientMain \
    -C build/client_main . \
    -C build/user_utils user_utils \
    -C temp_gson .

echo "Cleaning up temporary files..."

rm -rf temp_gson
rm -rf build

echo "Build complete!"

