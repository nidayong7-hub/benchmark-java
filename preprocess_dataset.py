#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
ShareGPT 数据集预处理脚本。
使用 HuggingFace Tokenizer 对数据集进行分词，
将精确的 token 数量写入 JSON，供 Java 基准测试工具使用。

使用方法:
    python3 preprocess_dataset.py \
        --tokenizer /_storage/disk/sata/1/Qwen3-Coder-Next \
        --input test_dataset.json \
        --output test_dataset_tokenized.json

输出格式（在原有字段基础上增加）:
    {
        "id": "1",
        "conversations": [...],
        "prompt_tokens": 23,      # 用户 prompt 的 token 数量
        "completion_tokens": 45   # GPT 回复的 token 数量（作为 max_tokens）
    }
"""

import argparse
import json
import sys

def main():
    parser = argparse.ArgumentParser(description="预处理 ShareGPT 数据集，添加精确 token 计数")
    parser.add_argument("--tokenizer", required=True, help="Tokenizer 路径（HuggingFace 模型目录或名称）")
    parser.add_argument("--input", required=True, help="输入的 ShareGPT 数据集 JSON 文件路径")
    parser.add_argument("--output", required=True, help="输出的带 token 计数的 JSON 文件路径")
    parser.add_argument("--trust-remote-code", action="store_true", help="是否信任远程代码")
    args = parser.parse_args()

    # 延迟导入，避免未安装时报错
    try:
        from transformers import AutoTokenizer
    except ImportError:
        print("错误: 请先安装 transformers 库: pip install transformers", file=sys.stderr)
        sys.exit(1)

    print(f"加载 Tokenizer: {args.tokenizer}")
    tokenizer = AutoTokenizer.from_pretrained(
        args.tokenizer,
        trust_remote_code=args.trust_remote_code
    )
    print(f"Tokenizer 加载成功，词表大小: {tokenizer.vocab_size}")

    print(f"读取数据集: {args.input}")
    with open(args.input, "r", encoding="utf-8") as f:
        dataset = json.load(f)

    total_prompt_tokens = 0
    total_completion_tokens = 0

    for entry in dataset:
        conversations = entry.get("conversations", [])
        user_prompt = ""
        gpt_response = ""

        for msg in conversations:
            from_who = msg.get("from", "")
            if from_who == "human" and not user_prompt:
                user_prompt = msg.get("value", "")
            elif from_who == "gpt" and not gpt_response:
                gpt_response = msg.get("value", "")

        # 使用 Tokenizer 计算精确的 token 数量
        prompt_tokens = len(tokenizer.encode(user_prompt)) if user_prompt else 0
        completion_tokens = len(tokenizer.encode(gpt_response)) if gpt_response else 128

        entry["prompt_tokens"] = prompt_tokens
        entry["completion_tokens"] = completion_tokens

        total_prompt_tokens += prompt_tokens
        total_completion_tokens += completion_tokens

    print(f"处理完成: {len(dataset)} 条数据")
    print(f"  总 prompt tokens: {total_prompt_tokens}")
    print(f"  总 completion tokens: {total_completion_tokens}")
    print(f"  平均 prompt tokens: {total_prompt_tokens / len(dataset):.1f}")
    print(f"  平均 completion tokens: {total_completion_tokens / len(dataset):.1f}")

    with open(args.output, "w", encoding="utf-8") as f:
        json.dump(dataset, f, ensure_ascii=False, indent=2)

    print(f"已保存至: {args.output}")

if __name__ == "__main__":
    main()
