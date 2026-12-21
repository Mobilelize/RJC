	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.05"
	.def	_ZN9hashbrown3map28HashMap$LT$K$C$V$C$S$C$A$GT$12contains_key17h6893171e8930700eE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN9hashbrown3map28HashMap$LT$K$C$V$C$S$C$A$GT$12contains_key17h6893171e8930700eE,unique,0
	.globl	_ZN9hashbrown3map28HashMap$LT$K$C$V$C$S$C$A$GT$12contains_key17h6893171e8930700eE
	.p2align	4
_ZN9hashbrown3map28HashMap$LT$K$C$V$C$S$C$A$GT$12contains_key17h6893171e8930700eE:
.seh_proc _ZN9hashbrown3map28HashMap$LT$K$C$V$C$S$C$A$GT$12contains_key17h6893171e8930700eE
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	cmp	qword ptr [rcx + 48], 0
	je	.LBB0_6
	mov	rsi, rcx
	mov	rdi, rdx
	call	_ZN4core4hash11BuildHasher8hash_one17h681b89704cee3a5bE
	mov	rcx, rax
	shr	rcx, 57
	mov	rdx, qword ptr [rsi + 24]
	mov	r8, qword ptr [rsi + 32]
	vmovd	xmm0, ecx
	vpbroadcastb	xmm0, xmm0
	lea	r9, [rdx - 16]
	mov	r10d, dword ptr [rdi]
	xor	r11d, r11d
	vpcmpeqd	xmm1, xmm1, xmm1
.LBB0_2:
	and	rax, r8
	vmovdqu	xmm2, xmmword ptr [rdx + rax]
	vpcmpeqb	xmm3, xmm2, xmm0
	vpmovmskb	esi, xmm3
	test	esi, esi
	je	.LBB0_5
.LBB0_3:
	xor	ecx, ecx
	tzcnt	ecx, esi
	add	rcx, rax
	and	rcx, r8
	shl	rcx, 4
	mov	rdi, r9
	sub	rdi, rcx
	mov	cl, 1
	cmp	r10d, dword ptr [rdi]
	je	.LBB0_7
	lea	ecx, [rsi - 1]
	and	cx, si
	mov	esi, ecx
	jne	.LBB0_3
	.p2align	4
.LBB0_5:
	vpcmpeqb	xmm2, xmm2, xmm1
	vpmovmskb	ecx, xmm2
	test	ecx, ecx
	jne	.LBB0_6
	add	rax, r11
	add	rax, 16
	add	r11, 16
	jmp	.LBB0_2
.LBB0_6:
	xor	ecx, ecx
.LBB0_7:
	mov	eax, ecx
	.seh_startepilogue
	add	rsp, 40
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
	.seh_endproc

	.def	_ZN9hashbrown3map28HashMap$LT$K$C$V$C$S$C$A$GT$6insert17h2d3b20ec8e2649fbE;
	.scl	2;
	.type	32;
	.endef
	.globl	__xmm@ffffffffffffffff0000000000000000
	.section	.rdata,"dr",discard,__xmm@ffffffffffffffff0000000000000000
	.p2align	4, 0x0
__xmm@ffffffffffffffff0000000000000000:
	.zero	8
	.quad	-1
	.globl	__real@ffffffff
	.section	.rdata,"dr",discard,__real@ffffffff
	.p2align	2, 0x0
__real@ffffffff:
	.zero	4,255
	.section	.text,"xr",one_only,_ZN9hashbrown3map28HashMap$LT$K$C$V$C$S$C$A$GT$6insert17h2d3b20ec8e2649fbE,unique,1
	.globl	_ZN9hashbrown3map28HashMap$LT$K$C$V$C$S$C$A$GT$6insert17h2d3b20ec8e2649fbE
	.p2align	4
_ZN9hashbrown3map28HashMap$LT$K$C$V$C$S$C$A$GT$6insert17h2d3b20ec8e2649fbE:
.seh_proc _ZN9hashbrown3map28HashMap$LT$K$C$V$C$S$C$A$GT$6insert17h2d3b20ec8e2649fbE
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbp
	.seh_pushreg rbp
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 48
	.seh_stackalloc 48
	.seh_endprologue
	mov	rsi, r8
	mov	edi, edx
	mov	rbx, rcx
	mov	dword ptr [rsp + 44], edx
	lea	rdx, [rsp + 44]
	call	_ZN4core4hash11BuildHasher8hash_one17h681b89704cee3a5bE
	cmp	qword ptr [rbx + 40], 0
	je	.LBB1_1
.LBB1_2:
	mov	rcx, qword ptr [rbx + 24]
	mov	r8, qword ptr [rbx + 32]
	mov	rdx, rax
	shr	rdx, 57
	vmovd	xmm0, edx
	vpbroadcastb	xmm0, xmm0
	xor	r11d, r11d
	vpcmpeqd	xmm1, xmm1, xmm1
	xor	r10d, r10d
.LBB1_3:
	and	rax, r8
	vmovdqu	xmm2, xmmword ptr [rcx + rax]
	vpcmpeqb	xmm3, xmm2, xmm0
	vpmovmskb	r14d, xmm3
	test	r14d, r14d
	je	.LBB1_6
.LBB1_4:
	xor	r12d, r12d
	tzcnt	r12d, r14d
	add	r12, rax
	and	r12, r8
	shl	r12, 4
	mov	r15, rcx
	sub	r15, r12
	cmp	edi, dword ptr [r15 - 16]
	je	.LBB1_15
	lea	ebp, [r14 - 1]
	and	bp, r14w
	mov	r14d, ebp
	jne	.LBB1_4
	.p2align	4
.LBB1_6:
	cmp	r11, 1
	je	.LBB1_9
	vpmovmskb	r9d, xmm2
	test	r9d, r9d
	je	.LBB1_17
	tzcnt	r9d, r9d
	add	r9, rax
	and	r9, r8
.LBB1_9:
	vpcmpeqb	xmm2, xmm2, xmm1
	vpmovmskb	r11d, xmm2
	test	r11d, r11d
	jne	.LBB1_12
	mov	r11d, 1
	jmp	.LBB1_11
.LBB1_17:
	xor	r11d, r11d
.LBB1_11:
	add	rax, r10
	add	rax, 16
	add	r10, 16
	jmp	.LBB1_3
.LBB1_15:
	mov	rdx, qword ptr [r15 - 8]
	mov	qword ptr [r15 - 8], rsi
	mov	eax, 1
	jmp	.LBB1_16
.LBB1_12:
	movzx	eax, byte ptr [rcx + r9]
	test	al, al
	jns	.LBB1_13
.LBB1_14:
	and	al, 1
	movzx	eax, al
	lea	r10, [r9 - 16]
	and	r10, r8
	mov	byte ptr [rcx + r9], dl
	mov	byte ptr [rcx + r10 + 16], dl
	vmovdqu	xmm0, xmmword ptr [rbx + 40]
	vpbroadcastd	xmm1, dword ptr [rip + __real@ffffffff]
	vpinsrq	xmm1, xmm1, rax, 0
	vpsubq	xmm0, xmm0, xmm1
	vmovdqu	xmmword ptr [rbx + 40], xmm0
	shl	r9, 4
	mov	rax, rcx
	sub	rax, r9
	neg	r9
	mov	dword ptr [rcx + r9 - 16], edi
	mov	qword ptr [rax - 8], rsi
	xor	eax, eax
.LBB1_16:
	.seh_startepilogue
	add	rsp, 48
	pop	rbx
	pop	rbp
	pop	rdi
	pop	rsi
	pop	r12
	pop	r14
	pop	r15
	.seh_endepilogue
	ret
.LBB1_1:
	lea	rcx, [rbx + 24]
	mov	edx, 1
	mov	r8, rbx
	mov	r9b, 1
	mov	r14, rax
	call	_ZN9hashbrown3raw21RawTable$LT$T$C$A$GT$14reserve_rehash17h70472759cb265bcdE
	mov	rax, r14
	jmp	.LBB1_2
.LBB1_13:
	vmovdqa	xmm0, xmmword ptr [rcx]
	vpmovmskb	eax, xmm0
	xor	r9d, r9d
	tzcnt	r9d, eax
	movzx	eax, byte ptr [rcx + r9]
	jmp	.LBB1_14
	.seh_endproc

