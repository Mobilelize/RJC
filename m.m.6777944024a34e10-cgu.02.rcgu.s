	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.02"
	.def	_ZN79_$LT$hashbrown..raw..RawTable$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17hb59886ec1cc4e218E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN79_$LT$hashbrown..raw..RawTable$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17hb59886ec1cc4e218E,unique,0
	.globl	_ZN79_$LT$hashbrown..raw..RawTable$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17hb59886ec1cc4e218E
	.p2align	4
_ZN79_$LT$hashbrown..raw..RawTable$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17hb59886ec1cc4e218E:
	mov	rdx, qword ptr [rcx + 8]
	test	rdx, rdx
	je	.LBB0_2
	mov	rax, rdx
	shl	rax, 4
	add	rdx, rax
	add	rdx, 33
	je	.LBB0_2
	mov	rcx, qword ptr [rcx]
	sub	rcx, rax
	add	rcx, -16
	mov	r8d, 16
	jmp	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB0_2:
	ret

	.def	_ZN9hashbrown3raw21RawTable$LT$T$C$A$GT$14reserve_rehash17h70472759cb265bcdE;
	.scl	2;
	.type	32;
	.endef
	.globl	__xmm@80808080808080808080808080808080
	.section	.rdata,"dr",discard,__xmm@80808080808080808080808080808080
	.p2align	4, 0x0
__xmm@80808080808080808080808080808080:
	.zero	16,128
	.globl	__real@80808080
	.section	.rdata,"dr",discard,__real@80808080
	.p2align	2, 0x0
__real@80808080:
	.zero	4,128
	.section	.text$unlikely,"xr",one_only,_ZN9hashbrown3raw21RawTable$LT$T$C$A$GT$14reserve_rehash17h70472759cb265bcdE,unique,1
	.globl	_ZN9hashbrown3raw21RawTable$LT$T$C$A$GT$14reserve_rehash17h70472759cb265bcdE
	.p2align	4
_ZN9hashbrown3raw21RawTable$LT$T$C$A$GT$14reserve_rehash17h70472759cb265bcdE:
.seh_proc _ZN9hashbrown3raw21RawTable$LT$T$C$A$GT$14reserve_rehash17h70472759cb265bcdE
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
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
	sub	rsp, 88
	.seh_stackalloc 88
	.seh_endprologue
	mov	rax, rdx
	mov	rbx, qword ptr [rcx + 24]
	add	rax, rbx
	jb	.LBB1_55
	mov	rdi, r8
	mov	rsi, rcx
	mov	rbp, qword ptr [rcx + 8]
	lea	r8, [rbp + 1]
	mov	rcx, r8
	shr	rcx, 3
	mov	rdx, r8
	and	rdx, -8
	sub	rdx, rcx
	cmp	rbp, 8
	cmovb	rdx, rbp
	mov	rcx, rdx
	shr	rcx
	cmp	rax, rcx
	jbe	.LBB1_25
	inc	rdx
	cmp	rdx, rax
	cmovbe	rdx, rax
	cmp	rdx, 15
	mov	qword ptr [rsp + 80], rdi
	jae	.LBB1_3
	mov	eax, edx
	and	eax, 8
	add	rax, 8
	cmp	rdx, 4
	mov	r13d, 4
	cmovae	r13, rax
	jmp	.LBB1_6
.LBB1_25:
	test	r8, r8
	je	.LBB1_26
	mov	r14, qword ptr [rsi]
	mov	rcx, r8
	shr	rcx, 4
	mov	eax, r8d
	and	eax, 15
	cmp	rax, 1
	sbb	rcx, -1
	mov	eax, ecx
	and	eax, 3
	cmp	rcx, 4
	jae	.LBB1_34
	xor	edx, edx
	jmp	.LBB1_29
.LBB1_3:
	mov	rax, rdx
	shr	rax, 61
	jne	.LBB1_55
	shl	rdx, 3
	movabs	rax, 2635249153387078803
	mulx	rax, rax, rax
	sub	rdx, rax
	shr	rdx
	add	rdx, rax
	shr	rdx, 2
	dec	rdx
	xor	eax, eax
	lzcnt	rax, rdx
	mov	rcx, -1
	shrx	r13, rcx, rax
	movabs	rax, 1152921504606846974
	cmp	r13, rax
	ja	.LBB1_55
	inc	r13
.LBB1_6:
	mov	rdi, r13
	shl	rdi, 4
	lea	r15, [r13 + 16]
	mov	r12, r15
	add	r12, rdi
	setb	al
	movabs	rcx, 9223372036854775792
	cmp	r12, rcx
	seta	cl
	or	cl, al
	je	.LBB1_7
.LBB1_55:
	mov	ecx, r9d
	call	_ZN9hashbrown3raw11Fallibility17capacity_overflow17hb2cae54af920b29cE
	jmp	.LBB1_54
.LBB1_7:
	mov	byte ptr [rsp + 40], r9b
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	edx, 16
	mov	rcx, r12
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB1_8
	mov	r14, rax
	add	r14, rdi
	mov	rcx, r14
	mov	dl, -1
	mov	r8, r15
	call	memset
	lea	r12, [r13 - 1]
	mov	rax, r13
	shr	rax, 3
	and	r13, -8
	sub	r13, rax
	cmp	r12, 8
	cmovb	r13, r12
	test	rbx, rbx
	je	.LBB1_10
	mov	qword ptr [rsp + 48], r13
	mov	qword ptr [rsp + 64], rbp
	mov	r15, qword ptr [rsi]
	vmovdqa	xmm0, xmmword ptr [r15]
	vpmovmskb	r13d, xmm0
	not	r13d
	lea	rax, [r15 - 16]
	mov	qword ptr [rsp + 72], rax
	mov	rbp, rbx
	xor	ebx, ebx
	mov	qword ptr [rsp + 40], r15
	mov	qword ptr [rsp + 56], rbp
	.p2align	4
.LBB1_15:
	test	r13w, r13w
	jne	.LBB1_18
	.p2align	4
.LBB1_16:
	vmovdqa	xmm0, xmmword ptr [r15 + 16]
	add	r15, 16
	vpmovmskb	r13d, xmm0
	add	rbx, 16
	cmp	r13d, 65535
	je	.LBB1_16
	not	r13d
.LBB1_18:
	xor	edi, edi
	tzcnt	edi, r13d
	add	rdi, rbx
	shl	rdi, 4
	mov	rdx, qword ptr [rsp + 72]
	sub	rdx, rdi
	mov	rcx, qword ptr [rsp + 80]
	call	_ZN4core4hash11BuildHasher8hash_one17h681b89704cee3a5bE
	mov	rcx, rax
	and	rcx, r12
	vmovdqu	xmm0, xmmword ptr [r14 + rcx]
	vpmovmskb	edx, xmm0
	test	edx, edx
	je	.LBB1_19
.LBB1_21:
	tzcnt	edx, edx
	add	rdx, rcx
	and	rdx, r12
	cmp	byte ptr [r14 + rdx], 0
	jns	.LBB1_22
.LBB1_23:
	blsr	r13d, r13d
	dec	rbp
	shr	rax, 57
	lea	rcx, [rdx - 16]
	and	rcx, r12
	mov	byte ptr [r14 + rdx], al
	mov	byte ptr [r14 + rcx + 16], al
	mov	rax, qword ptr [rsp + 40]
	sub	rax, rdi
	shl	rdx, 4
	neg	rdx
	vmovdqu	xmm0, xmmword ptr [rax - 16]
	vmovdqu	xmmword ptr [r14 + rdx - 16], xmm0
	test	rbp, rbp
	jne	.LBB1_15
	jmp	.LBB1_24
.LBB1_19:
	mov	r8d, 16
.LBB1_20:
	add	rcx, r8
	and	rcx, r12
	vmovdqu	xmm0, xmmword ptr [r14 + rcx]
	vpmovmskb	edx, xmm0
	add	r8, 16
	test	edx, edx
	jne	.LBB1_21
	jmp	.LBB1_20
.LBB1_22:
	vmovdqa	xmm0, xmmword ptr [r14]
	vpmovmskb	ecx, xmm0
	xor	edx, edx
	tzcnt	edx, ecx
	jmp	.LBB1_23
.LBB1_26:
	xor	eax, eax
	jmp	.LBB1_52
.LBB1_34:
	movabs	rdx, 2305843009213693948
	and	rcx, rdx
	xor	r9d, r9d
	vpxor	xmm0, xmm0, xmm0
	vpbroadcastd	xmm1, dword ptr [rip + __real@80808080]
	.p2align	4
.LBB1_35:
	vpcmpgtb	xmm2, xmm0, xmmword ptr [r14 + r9]
	vpor	xmm2, xmm2, xmm1
	vmovdqa	xmmword ptr [r14 + r9], xmm2
	vpcmpgtb	xmm2, xmm0, xmmword ptr [r14 + r9 + 16]
	vpor	xmm2, xmm2, xmm1
	vmovdqa	xmmword ptr [r14 + r9 + 16], xmm2
	vpcmpgtb	xmm2, xmm0, xmmword ptr [r14 + r9 + 32]
	vpor	xmm2, xmm2, xmm1
	vmovdqa	xmmword ptr [r14 + r9 + 32], xmm2
	lea	rdx, [r9 + 64]
	vpcmpgtb	xmm2, xmm0, xmmword ptr [r14 + r9 + 48]
	vpor	xmm2, xmm2, xmm1
	vmovdqa	xmmword ptr [r14 + r9 + 48], xmm2
	mov	r9, rdx
	add	rcx, -4
	jne	.LBB1_35
.LBB1_29:
	test	rax, rax
	je	.LBB1_32
	add	rdx, r14
	shl	eax, 4
	xor	ecx, ecx
	vpxor	xmm0, xmm0, xmm0
	vpbroadcastd	xmm1, dword ptr [rip + __real@80808080]
	.p2align	4
.LBB1_31:
	vpcmpgtb	xmm2, xmm0, xmmword ptr [rdx + rcx]
	vpor	xmm2, xmm2, xmm1
	vmovdqa	xmmword ptr [rdx + rcx], xmm2
	add	rcx, 16
	cmp	rax, rcx
	jne	.LBB1_31
.LBB1_32:
	cmp	r8, 16
	jb	.LBB1_36
	mov	rcx, r8
	mov	r8d, 16
.LBB1_37:
	add	rcx, r14
	mov	rdx, r14
	call	memmove
	xor	r15d, r15d
	xor	r12d, r12d
	jmp	.LBB1_38
	.p2align	4
.LBB1_40:
	lea	rdx, [r14 + r13]
	add	rdx, -16
	mov	rcx, rdi
	call	_ZN4core4hash11BuildHasher8hash_one17h681b89704cee3a5bE
	mov	rcx, qword ptr [rsi + 8]
	mov	rdx, rcx
	and	rdx, rax
	vmovdqu	xmm0, xmmword ptr [r14 + rdx]
	vpmovmskb	r8d, xmm0
	mov	r9, rdx
	test	r8d, r8d
	je	.LBB1_41
.LBB1_43:
	tzcnt	r8d, r8d
	add	r8, r9
	and	r8, rcx
	cmp	byte ptr [r14 + r8], 0
	jns	.LBB1_44
.LBB1_45:
	mov	r9, r12
	sub	r9, rdx
	mov	r10, r8
	sub	r10, rdx
	xor	r10, r9
	and	r10, rcx
	cmp	r10, 16
	jb	.LBB1_48
	mov	rdx, r8
	shl	rdx, 4
	neg	rdx
	add	rdx, r14
	add	rdx, -16
	movzx	r9d, byte ptr [r14 + r8]
	shr	rax, 57
	lea	r10, [r8 - 16]
	and	r10, rcx
	mov	byte ptr [r14 + r8], al
	mov	r14, qword ptr [rsi]
	mov	byte ptr [r14 + r10 + 16], al
	cmp	r9b, -1
	je	.LBB1_49
	mov	rax, qword ptr [rbx]
	mov	rcx, qword ptr [rdx]
	mov	qword ptr [rbx], rcx
	mov	qword ptr [rdx], rax
	mov	rax, qword ptr [rbx + 8]
	mov	rcx, qword ptr [rdx + 8]
	mov	qword ptr [rbx + 8], rcx
	mov	qword ptr [rdx + 8], rax
	mov	r14, qword ptr [rsi]
	jmp	.LBB1_40
.LBB1_41:
	mov	r10d, 16
	mov	r9, rdx
.LBB1_42:
	add	r9, r10
	and	r9, rcx
	vmovdqu	xmm0, xmmword ptr [r14 + r9]
	vpmovmskb	r8d, xmm0
	add	r10, 16
	test	r8d, r8d
	jne	.LBB1_43
	jmp	.LBB1_42
.LBB1_44:
	vmovdqa	xmm0, xmmword ptr [r14]
	vpmovmskb	r8d, xmm0
	tzcnt	r8d, r8d
	jmp	.LBB1_45
	.p2align	4
.LBB1_48:
	shr	rax, 57
	lea	rdx, [r12 - 16]
	and	rcx, rdx
	mov	byte ptr [r14 + r12], al
	mov	r14, qword ptr [rsi]
	mov	byte ptr [r14 + rcx + 16], al
.LBB1_50:
	cmp	r12, rbp
	lea	r12, [r12 + 1]
	je	.LBB1_51
.LBB1_38:
	cmp	r15b, byte ptr [r14 + r12]
	jno	.LBB1_50
	mov	rbx, r12
	not	rbx
	shl	rbx, 4
	add	rbx, r14
	mov	r13, r12
	neg	r13
	shl	r13, 4
	jmp	.LBB1_40
.LBB1_49:
	lea	rax, [r12 - 16]
	and	rax, qword ptr [rsi + 8]
	mov	byte ptr [r14 + r12], -1
	mov	byte ptr [r14 + rax + 16], -1
	vmovdqu	xmm0, xmmword ptr [rbx]
	vmovdqu	xmmword ptr [rdx], xmm0
	jmp	.LBB1_50
.LBB1_51:
	mov	rcx, qword ptr [rsi + 8]
	mov	rbx, qword ptr [rsi + 24]
	lea	rax, [rcx + 1]
	mov	rdx, rax
	shr	rdx, 3
	and	rax, -8
	sub	rax, rdx
	cmp	rcx, 8
	cmovb	rax, rcx
.LBB1_52:
	sub	rax, rbx
	mov	qword ptr [rsi + 16], rax
	movabs	rax, -9223372036854775807
.LBB1_53:
.LBB1_54:
	.seh_startepilogue
	add	rsp, 88
	pop	rbx
	pop	rbp
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	.seh_endepilogue
	ret
.LBB1_24:
	mov	rbp, qword ptr [rsp + 64]
	mov	rbx, qword ptr [rsp + 56]
	mov	r13, qword ptr [rsp + 48]
	jmp	.LBB1_11
.LBB1_8:
	mov	edx, 16
	movzx	ecx, byte ptr [rsp + 40]
	mov	r8, r12
	call	_ZN9hashbrown3raw11Fallibility9alloc_err17h72770cec3681b3c8E
	jmp	.LBB1_54
.LBB1_10:
	mov	rax, qword ptr [rsi]
	mov	qword ptr [rsp + 40], rax
.LBB1_11:
	sub	r13, rbx
	mov	qword ptr [rsi], r14
	mov	qword ptr [rsi + 8], r12
	mov	qword ptr [rsi + 16], r13
	movabs	rax, -9223372036854775807
	test	rbp, rbp
	je	.LBB1_53
	mov	rdx, rbp
	shl	rdx, 4
	add	rdx, 31
	and	rdx, -16
	add	rbp, rdx
	add	rbp, 17
	je	.LBB1_53
	mov	rcx, qword ptr [rsp + 40]
	sub	rcx, rdx
	mov	r8d, 16
	mov	rdx, rbp
	mov	rsi, rax
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	mov	rax, rsi
	jmp	.LBB1_53
.LBB1_36:
	mov	ecx, 16
	jmp	.LBB1_37
	.seh_endproc

	.def	_ZN9hashbrown3raw21RawTable$LT$T$C$A$GT$7reserve17hd7e89d216e3c545fE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN9hashbrown3raw21RawTable$LT$T$C$A$GT$7reserve17hd7e89d216e3c545fE,unique,2
	.globl	_ZN9hashbrown3raw21RawTable$LT$T$C$A$GT$7reserve17hd7e89d216e3c545fE
	.p2align	4
_ZN9hashbrown3raw21RawTable$LT$T$C$A$GT$7reserve17hd7e89d216e3c545fE:
	cmp	rdx, qword ptr [rcx + 16]
	ja	.LBB2_2
	ret
.LBB2_2:
	mov	r9b, 1
	jmp	_ZN9hashbrown3raw21RawTable$LT$T$C$A$GT$14reserve_rehash17h70472759cb265bcdE

